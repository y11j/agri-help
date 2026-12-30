package cn.agri.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.LocalDate;
import java.util.*;
import static cn.agri.common.Rules.*;

@Service
public class AiReviewService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final DeepSeekReviewer reviewer;
    private final MarketplaceInbox inbox;
    private final TransactionTemplate tx;
    @Value("${ai.review.scheduling-enabled:true}") boolean scheduling=true;
    public AiReviewService(JdbcTemplate db,ObjectMapper json,DeepSeekReviewer reviewer,MarketplaceInbox inbox,
                           PlatformTransactionManager manager) {
        this.db=db;this.json=json;this.reviewer=reviewer;this.inbox=inbox;this.tx=new TransactionTemplate(manager);
    }
    private String table(String kind) { check(List.of("PRODUCT","DEMAND").contains(kind),"审核类型无效");return kind.equals("PRODUCT")?"products":"marketplace_demands"; }
    public String snapshot(String kind,long target) {
        String fields=kind.equals("PRODUCT")?"t.category_id,t.name,t.origin,t.quantity,t.unit,t.price,t.reason,t.image,t.supply_start,t.supply_date":"t.category_id,t.name,t.quantity,t.unit,t.deadline,t.description,t.delivery_region";
        var row=found(db.queryForList("SELECT "+fields+",c.name category,c.enabled category_enabled,u.enabled owner_enabled FROM "+table(kind)+" t JOIN categories c ON c.id=t.category_id JOIN users u ON u.id=t."+(kind.equals("PRODUCT")?"owner_id":"buyer_id")+" WHERE t.id=?",target).stream().findFirst().orElse(null));
        Map<String,String> clean=new TreeMap<>();row.forEach((key,value)->clean.put(key,value instanceof Boolean flag?(flag?"1":"0"):Objects.toString(value,"")));
        try{return json.writeValueAsString(clean);}catch(Exception e){throw new IllegalStateException("Cannot encode review");}
    }
    // Called inside the submission transaction; rolled-back submissions never enter the queue.
    public void enqueue(String kind,long target) {
        String snapshot=snapshot(kind,target);
        db.update("UPDATE ai_review_jobs SET state='STALE',finished_at=CURRENT_TIMESTAMP(3) WHERE kind=? AND target_id=? AND state IN ('QUEUED','PROCESSING','HUMAN')",kind,target);
        String name;try{name=json.readTree(snapshot).path("name").asText();}catch(Exception e){throw new IllegalStateException();}
        db.update("INSERT INTO ai_review_jobs(kind,target_id,name,snapshot,state,reason,policy_version,finished_at) VALUES (?,?,?,?,?,?,?,?)",kind,target,name,snapshot,
                reviewer.ready()?"QUEUED":"HUMAN",reviewer.ready()?"":"AI未启用或Key未配置，请人工审核",
                "agri-v3-t"+Math.round(reviewer.threshold()*100),reviewer.ready()?null:java.sql.Timestamp.from(java.time.Instant.now()));
    }
    @Scheduled(fixedDelayString="${ai.review.poll-ms:5000}",initialDelayString="${ai.review.initial-delay-ms:10000}")
    public void tick() { if(scheduling)try{processNext();}catch(Exception e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("AI review worker paused: {}",e.getClass().getSimpleName());} }
    public boolean processNext() {
        // Recover abandoned work even if AI was disabled after a worker started.
        db.update("UPDATE ai_review_jobs SET state='HUMAN',reason='AI任务超时，请人工复查',finished_at=CURRENT_TIMESTAMP(3) WHERE state='PROCESSING' AND started_at<DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 10 MINUTE)");
        if(!reviewer.ready())return false;
        var job=tx.execute(status->{
            var rows=db.queryForList("SELECT * FROM ai_review_jobs WHERE state='QUEUED' ORDER BY id LIMIT 1 FOR UPDATE");
            if(rows.isEmpty())return null;
            var item=rows.get(0);db.update("UPDATE ai_review_jobs SET state='PROCESSING',model=?,started_at=CURRENT_TIMESTAMP(3) WHERE id=?",reviewer.model,id(item,"id"));return item;
        });
        if(job==null)return false;
        DeepSeekReviewer.Verdict verdict;
        try{verdict=reviewer.review(job.get("kind").toString(),job.get("snapshot").toString());}
        catch(Exception e){if(e instanceof InterruptedException)Thread.currentThread().interrupt();verdict=new DeepSeekReviewer.Verdict("ERROR",null,DeepSeekReviewer.failureReason(e),false);}
        finish(job,verdict);return true;
    }
    public void finish(Map<String,Object> job,DeepSeekReviewer.Verdict verdict) {
        tx.executeWithoutResult(status->{
            String kind=job.get("kind").toString();long target=id(job,"target_id"),jid=id(job,"id");
            // Match the submission lock order. Never hold a DB lock while calling DeepSeek.
            var rows=db.queryForList("SELECT * FROM "+table(kind)+" WHERE id=? FOR UPDATE",target);
            var jobs=db.queryForList("SELECT state FROM ai_review_jobs WHERE id=? FOR UPDATE",jid);
            if(jobs.isEmpty()||!"PROCESSING".equals(jobs.get(0).get("state")))return;
            if(rows.isEmpty()||!"PENDING".equals(rows.get(0).get("status"))||!snapshot(kind,target).equals(job.get("snapshot"))) {
                db.update("UPDATE ai_review_jobs SET state='STALE',reason='内容已修改或已由人工处理',finished_at=CURRENT_TIMESTAMP(3) WHERE id=?",jid);return;
            }
            var item=rows.get(0);
            boolean expired=LocalDate.parse(item.get(kind.equals("PRODUCT")?"supply_date":"deadline").toString()).isBefore(LocalDate.now());
            boolean enabledOwner=false;
            try{var saved=json.readTree(job.get("snapshot").toString());enabledOwner=saved.path("owner_enabled").asText().equals("1")&&saved.path("category_enabled").asText().equals("1");}catch(Exception ignored){}
            List<String> blockers=new ArrayList<>();
            if(!enabledOwner)blockers.add("发布账号或分类已停用");
            if(expired)blockers.add("内容已过截止日期");
            boolean failed="ERROR".equals(verdict.decision());
            if(!failed && (verdict.confidence()==null||!Double.isFinite(verdict.confidence())||verdict.confidence()<reviewer.threshold()))
                blockers.add(verdict.confidence()==null||!Double.isFinite(verdict.confidence()) ? "未取得有效置信度，需人工确认"
                    : String.format(java.util.Locale.ROOT,"转人工原因：置信度%.1f%%低于本次自动通过门槛%.1f%%，不代表已判定违规",verdict.confidence()*100,reviewer.threshold()*100));
            if(!failed&&kind.equals("PRODUCT")&&!verdict.imageChecked())blockers.add("图片未确认");
            if(!failed&&!"APPROVE".equals(verdict.decision()))blockers.add("REJECT".equals(verdict.decision())?"AI建议驳回，须由管理员确认":"AI建议人工复查");
            String state=!failed&&blockers.isEmpty()?"APPROVED":"HUMAN";
            String reason=(failed||blockers.isEmpty()?"":String.join("；",blockers)+"。")+verdict.reason();
            if(reason.length()>500)reason=reason.substring(0,500);
            if(!state.equals("HUMAN")) {
                if(kind.equals("PRODUCT"))db.update("UPDATE products SET status=? WHERE id=?",state,target);
                else db.update("UPDATE marketplace_demands SET status=?,review_comment=? WHERE id=?",state,reason,target);
                inbox.send(id(item,kind.equals("PRODUCT")?"owner_id":"buyer_id"),kind,target,
                        (kind.equals("PRODUCT")?"农产品":"采购需求")+"AI审核"+(state.equals("APPROVED")?"通过：":"驳回：")+item.get("name"));
                if(state.equals("APPROVED")&&kind.equals("PRODUCT")) {
                    String category=db.queryForObject("SELECT name FROM categories WHERE id=?",String.class,item.get("category_id"));
                    inbox.notifyBuyers(target,item.get("name").toString(),category);
                }
            }else inbox.sendToAdmins(kind,target,"需要人工复查："+item.get("name"));
            db.update("UPDATE ai_review_jobs SET state=?,decision=?,confidence=?,reason=?,finished_at=CURRENT_TIMESTAMP(3) WHERE id=?",state,verdict.decision(),verdict.confidence(),reason,jid);
        });
    }
    public Map<String,Object> dashboard(Map<String,Object> actor,String kind) {
        role(actor,"ADMIN");table(kind);
        var rows=db.queryForList("SELECT j.id,j.kind,j.target_id,j.name,j.state,j.model,j.policy_version,j.decision,j.confidence,j.reason,j.created_at,j.finished_at,t.status target_status FROM ai_review_jobs j JOIN "+table(kind)+" t ON t.id=j.target_id WHERE j.kind=? AND j.id=(SELECT MAX(k.id) FROM ai_review_jobs k WHERE k.kind=j.kind AND k.target_id=j.target_id) ORDER BY j.id DESC LIMIT 100",kind);
        var counts=db.queryForMap("SELECT COUNT(*) pending,COALESCE(SUM(j.state='QUEUED'),0) queued,COALESCE(SUM(j.state='PROCESSING'),0) processing,COALESCE(SUM(j.state='HUMAN'),0) human,COALESCE(SUM(j.id IS NULL OR j.state='STALE'),0) unqueued FROM "+table(kind)+" t LEFT JOIN ai_review_jobs j ON j.kind=? AND j.target_id=t.id AND j.id=(SELECT MAX(k.id) FROM ai_review_jobs k WHERE k.kind=j.kind AND k.target_id=j.target_id) WHERE t.status='PENDING'",kind);
        return params("enabled",reviewer.enabled,"configured",reviewer.key!=null&&!reviewer.key.isBlank(),"ready",reviewer.ready(),"model",reviewer.model,"auto_reject",false,"threshold",reviewer.threshold(),"summary",counts,"items",rows.stream().map(this::displayResult).toList());
    }
    public int queuePending(Map<String,Object> actor,String kind) {
        role(actor,"ADMIN");check(reviewer.ready(),"请先在本地后端配置DeepSeek Key并启用AI审核");table(kind);
        return tx.execute(status->{
            var rows=db.queryForList("SELECT t.id FROM "+table(kind)+" t WHERE t.status='PENDING' AND NOT EXISTS(SELECT 1 FROM ai_review_jobs j WHERE j.kind=? AND j.target_id=t.id AND (j.state IN ('QUEUED','PROCESSING') OR (j.state='HUMAN' AND j.model<>''))) ORDER BY t.id LIMIT 100 FOR UPDATE",kind);
            for(var row:rows)enqueue(kind,id(row,"id"));return rows.size();
        });
    }
    public void retry(Map<String,Object> actor,String kind,long target) {
        role(actor,"ADMIN");table(kind);check(reviewer.ready(),"请先配置并启用AI审核");
        tx.executeWithoutResult(status->{
            var item=found(db.queryForList("SELECT status FROM "+table(kind)+" WHERE id=? FOR UPDATE",target).stream().findFirst().orElse(null));
            check("PENDING".equals(item.get("status")),"仅待审核内容可以重新进行AI审核");
            check(db.queryForObject("SELECT COUNT(*) FROM ai_review_jobs WHERE kind=? AND target_id=? AND state IN ('QUEUED','PROCESSING')",Long.class,kind,target)==0,"该内容正在排队或审核，请勿重复提交");
            enqueue(kind,target);
        });
    }
    // Caller already holds the target row lock; keep the same lock order as finish().
    public void invalidate(String kind,long target) {
        table(kind);
        db.update("UPDATE ai_review_jobs SET state='STALE',reason=LEFT(CONCAT('任务失效：内容已修改、撤回或由人工处理。',reason),500),finished_at=CURRENT_TIMESTAMP(3) WHERE kind=? AND target_id=? AND state IN ('QUEUED','PROCESSING','HUMAN')",kind,target);
    }
    public Map<String,Object> inspect(Map<String,Object> actor,String kind,long target) {
        role(actor,"ADMIN");table(kind);
        var item=found(db.queryForList("SELECT status FROM "+table(kind)+" WHERE id=?",target).stream().findFirst().orElse(null));
        return params("target_status",item.get("status"),"snapshot",readSnapshot(snapshot(kind,target)),"history",db.queryForList("SELECT id,state,decision,confidence,reason,model,policy_version,created_at,started_at,finished_at FROM ai_review_jobs WHERE kind=? AND target_id=? ORDER BY id DESC LIMIT 30",kind,target).stream().map(this::displayResult).toList());
    }
    private Map<String,Object> displayResult(Map<String,Object> row) {
        String reason=Objects.toString(row.get("reason"),"");
        boolean legacy=Objects.equals(row.get("decision"),"HUMAN")&&row.get("confidence") instanceof Number score&&score.doubleValue()==0
            &&List.of("AI返回结果无效","AI接口不可用","AI请求超时","AI身份认证失败","AI服务余额不足","AI请求过于频繁","AI网络连接","AI请求或模型配置").stream().anyMatch(reason::contains);
        if(legacy){row.put("decision","ERROR");row.put("confidence",null);int separator=reason.indexOf('。');if(separator>=0)row.put("reason",reason.substring(separator+1));}
        return row;
    }
    private Object readSnapshot(String value) {
        try{return json.readTree(value);}catch(Exception e){throw new IllegalStateException("Cannot decode review");}
    }
    public List<Map<String,Object>> history(long target) {
        return db.queryForList("SELECT id,CASE WHEN state='APPROVED' THEN 'APPROVED' ELSE 'REJECTED' END result,reason comment,'DeepSeek AI' admin_name,finished_at created_at FROM ai_review_jobs WHERE kind='PRODUCT' AND target_id=? AND state IN ('APPROVED','REJECTED') ORDER BY id DESC",target);
    }
}
