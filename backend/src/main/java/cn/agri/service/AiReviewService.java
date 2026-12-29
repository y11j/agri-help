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
                           PlatformTransactionManager manager,MarketplaceProfiles profiles) {
        this.db=db;this.json=json;this.reviewer=reviewer;this.inbox=inbox;this.tx=new TransactionTemplate(manager);
    }
    private String table(String kind) { check(List.of("PRODUCT","DEMAND").contains(kind),"审核类型无效");return kind.equals("PRODUCT")?"products":"marketplace_demands"; }
    public String snapshot(String kind,long target) {
        String fields=kind.equals("PRODUCT")?"t.name,t.origin,t.quantity,t.unit,t.price,t.reason,t.image,t.supply_start,t.supply_date":"t.name,t.quantity,t.unit,t.deadline,t.description,t.delivery_region";
        var row=found(db.queryForList("SELECT "+fields+",c.name category,c.enabled category_enabled,u.enabled owner_enabled FROM "+table(kind)+" t JOIN categories c ON c.id=t.category_id JOIN users u ON u.id=t."+(kind.equals("PRODUCT")?"owner_id":"buyer_id")+" WHERE t.id=?",target).stream().findFirst().orElse(null));
        Map<String,String> clean=new TreeMap<>();row.forEach((key,value)->clean.put(key,value instanceof Boolean flag?(flag?"1":"0"):Objects.toString(value,"")));
        try{return json.writeValueAsString(clean);}catch(Exception e){throw new IllegalStateException("Cannot encode review");}
    }
    // Called inside the submission transaction; rolled-back submissions never enter the queue.
    public void enqueue(String kind,long target) {
        String snapshot=snapshot(kind,target);
        db.update("UPDATE ai_review_jobs SET state='STALE',finished_at=CURRENT_TIMESTAMP(3) WHERE kind=? AND target_id=? AND state IN ('QUEUED','PROCESSING','HUMAN')",kind,target);
        String name;try{name=json.readTree(snapshot).path("name").asText();}catch(Exception e){throw new IllegalStateException();}
        db.update("INSERT INTO ai_review_jobs(kind,target_id,name,snapshot,state,reason) VALUES (?,?,?,?,?,?)",kind,target,name,snapshot,
                reviewer.ready()?"QUEUED":"HUMAN",reviewer.ready()?"":"AI未启用或Key未配置，请人工审核");
    }
    @Scheduled(fixedDelayString="${ai.review.poll-ms:5000}",initialDelayString="${ai.review.initial-delay-ms:10000}")
    public void tick() { if(scheduling&&reviewer.ready())try{processNext();}catch(Exception e){org.slf4j.LoggerFactory.getLogger(getClass()).warn("AI review worker paused: {}",e.getClass().getSimpleName());} }
    public boolean processNext() {
        if(!reviewer.ready())return false;
        var job=tx.execute(status->{
            db.update("UPDATE ai_review_jobs SET state='HUMAN',reason='AI任务超时，请人工复查',finished_at=CURRENT_TIMESTAMP(3) WHERE state='PROCESSING' AND started_at<DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 10 MINUTE)");
            var rows=db.queryForList("SELECT * FROM ai_review_jobs WHERE state='QUEUED' ORDER BY id LIMIT 1 FOR UPDATE");
            if(rows.isEmpty())return null;
            var item=rows.get(0);db.update("UPDATE ai_review_jobs SET state='PROCESSING',model=?,started_at=CURRENT_TIMESTAMP(3) WHERE id=?",reviewer.model,id(item,"id"));return item;
        });
        if(job==null)return false;
        DeepSeekReviewer.Verdict verdict;
        try{verdict=reviewer.review(job.get("kind").toString(),job.get("snapshot").toString());}
        catch(Exception e){if(e instanceof InterruptedException)Thread.currentThread().interrupt();verdict=new DeepSeekReviewer.Verdict("HUMAN",0,"AI接口不可用或返回结果无效，请人工复查",false);}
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
            var item=rows.get(0);boolean approve=verdict.decision().equals("APPROVE");
            boolean expired=LocalDate.parse(item.get(kind.equals("PRODUCT")?"supply_date":"deadline").toString()).isBefore(LocalDate.now());
            boolean enabledOwner=false;
            try{var saved=json.readTree(job.get("snapshot").toString());enabledOwner=saved.path("owner_enabled").asText().equals("1")&&saved.path("category_enabled").asText().equals("1");}catch(Exception ignored){}
            boolean valid=enabledOwner&&verdict.confidence()>=reviewer.threshold()&&!expired&&(!kind.equals("PRODUCT")||verdict.imageChecked());
            String state=valid&&approve?"APPROVED":"HUMAN";
            String reason=verdict.reason();if(expired)reason="内容已过截止日期，请人工处理";
            else if(kind.equals("PRODUCT")&&!verdict.imageChecked()&&!state.equals("APPROVED"))reason="图片未确认；"+reason;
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
        var rows=db.queryForList("SELECT j.id,j.kind,j.target_id,j.name,j.state,j.model,j.decision,j.confidence,j.reason,j.created_at,j.finished_at,t.status target_status FROM ai_review_jobs j JOIN "+table(kind)+" t ON t.id=j.target_id WHERE j.kind=? AND j.id=(SELECT MAX(k.id) FROM ai_review_jobs k WHERE k.kind=j.kind AND k.target_id=j.target_id) ORDER BY j.id DESC LIMIT 100",kind);
        return params("enabled",reviewer.enabled,"configured",reviewer.key!=null&&!reviewer.key.isBlank(),"ready",reviewer.ready(),"model",reviewer.model,"auto_reject",false,"threshold",reviewer.threshold(),"items",rows);
    }
    public int queuePending(Map<String,Object> actor,String kind) {
        role(actor,"ADMIN");check(reviewer.ready(),"请先在本地后端配置DeepSeek Key并启用AI审核");table(kind);
        return tx.execute(status->{
            var rows=db.queryForList("SELECT t.id FROM "+table(kind)+" t WHERE t.status='PENDING' AND NOT EXISTS(SELECT 1 FROM ai_review_jobs j WHERE j.kind=? AND j.target_id=t.id AND j.state IN ('QUEUED','PROCESSING')) ORDER BY t.id LIMIT 100 FOR UPDATE",kind);
            for(var row:rows)enqueue(kind,id(row,"id"));return rows.size();
        });
    }
    public List<Map<String,Object>> history(long target) {
        return db.queryForList("SELECT id,CASE WHEN state='APPROVED' THEN 'APPROVED' ELSE 'REJECTED' END result,reason comment,'DeepSeek AI' admin_name,finished_at created_at FROM ai_review_jobs WHERE kind='PRODUCT' AND target_id=? AND state IN ('APPROVED','REJECTED') ORDER BY id DESC",target);
    }
}
