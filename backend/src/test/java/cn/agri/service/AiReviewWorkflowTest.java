package cn.agri.service;

import cn.agri.mapper.UserMapper;
import cn.agri.Passwords;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;
import static cn.agri.common.Rules.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real MySQL, rolled back after each test. Model is mocked: no external requests or charges. */
@SpringBootTest(properties="ai.review.scheduling-enabled=false")
@AutoConfigureMockMvc @Transactional
class AiReviewWorkflowTest {
    @Autowired AiReviewService ai;
    @Autowired ProductService products;
    @Autowired MarketplaceService market;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired UserMapper users;
    @Autowired MockMvc mvc;
    @MockitoBean DeepSeekReviewer reviewer;
    Map<String,Object> farmer,admin,buyer;
    MockHttpSession adminSession,farmerSession;

    Map<String,Object> account(String role) {
        var user=params("username","ai"+UUID.randomUUID().toString().replace("-","").substring(0,16),"password",Passwords.hash("Demo123456"),"name","AI测试"+role,"phone","13800138000","role",role);
        users.insert(user);return user;
    }
    MockHttpSession login(Map<String,Object> user)throws Exception {
        return (MockHttpSession)mvc.perform(post("/api/auth/login").contentType("application/json").content(json.writeValueAsString(params("username",user.get("username"),"password","Demo123456"))))
            .andExpect(status().isOk()).andReturn().getRequest().getSession();
    }
    @BeforeEach void setup()throws Exception {
        farmer=account("FARMER");admin=account("ADMIN");buyer=account("BUYER");
        adminSession=login(admin);farmerSession=login(farmer);
        when(reviewer.ready()).thenReturn(false);when(reviewer.threshold()).thenReturn(.95);
        reviewer.model="test-model";
    }
    Map<String,Object> input() {
        return params("name","AI测试苹果","category_id",1,"origin","湖南长沙","quantity",100,"price",2.5,"unit","斤","supply_start",LocalDate.now().toString(),"supply_date",LocalDate.now().plusDays(10).toString(),"image","/demo/fruit.svg","reason","集中上市，寻找渠道","phone","13800138000");
    }
    long product() {return products.save(farmer,null,input());}
    Map<String,Object> job(String kind,long target) {return db.queryForMap("SELECT * FROM ai_review_jobs WHERE kind=? AND target_id=? ORDER BY id DESC LIMIT 1",kind,target);}
    Map<String,Object> processing(String kind,long target) {
        var job=job(kind,target);
        db.update("UPDATE ai_review_jobs SET state='PROCESSING',model='test-model',started_at=CURRENT_TIMESTAMP(3) WHERE id=?",job.get("id"));
        return job;
    }
    String productStatus(long target) {return db.queryForObject("SELECT status FROM products WHERE id=?",String.class,target);}
    DeepSeekReviewer.Verdict approve(double score,boolean image) {return new DeepSeekReviewer.Verdict("APPROVE",score,"信息与图片基本一致",image);}

    @Test void disabledSubmissionsRemainForHumanReview() {
        long pid=product();assertEquals("PENDING",productStatus(pid));
        assertEquals("HUMAN",job("PRODUCT",pid).get("state"));
        assertNotNull(job("PRODUCT",pid).get("finished_at"));
    }
    @Test void qualifiedProductIsPublishedOnceAndVisibleInHistory() {
        long pid=product();var job=processing("PRODUCT",pid);
        ai.finish(job,approve(.98,true));
        assertEquals("APPROVED",productStatus(pid));assertEquals("APPROVED",job("PRODUCT",pid).get("state"));
        assertEquals(1,ai.history(pid).size());
        int notices=db.queryForObject("SELECT COUNT(*) FROM marketplace_inbox WHERE recipient_id=?",Integer.class,farmer.get("id"));
        ai.finish(job,approve(.99,true));
        assertEquals(notices,db.queryForObject("SELECT COUNT(*) FROM marketplace_inbox WHERE recipient_id=?",Integer.class,farmer.get("id")));
    }
    @Test void lowConfidenceAndUncheckedImageExplainHumanReview() {
        long pid=product();ai.finish(processing("PRODUCT",pid),approve(.8,false));
        assertEquals("PENDING",productStatus(pid));var saved=job("PRODUCT",pid);
        assertEquals("HUMAN",saved.get("state"));
        assertTrue(saved.get("reason").toString().contains("低于本次自动通过门槛"));assertTrue(saved.get("reason").toString().contains("图片未确认"));
    }
    @Test void technicalFailureDoesNotInventImageOrConfidenceProblems() {
        long pid=product();ai.finish(processing("PRODUCT",pid),new DeepSeekReviewer.Verdict("ERROR",null,"AI分析失败：模型返回空内容（已重试一次）",false));
        var saved=job("PRODUCT",pid);assertEquals("PENDING",productStatus(pid));
        assertEquals("ERROR",saved.get("decision"));assertNull(saved.get("confidence"));
        assertFalse(saved.get("reason").toString().contains("置信度"));assertFalse(saved.get("reason").toString().contains("图片未确认"));
    }
    @Test void eightyFivePercentPolicyStillRequiresPositiveDecisionAndImage() {
        when(reviewer.threshold()).thenReturn(.85);
        long qualified=product();ai.finish(processing("PRODUCT",qualified),approve(.85,true));assertEquals("APPROVED",productStatus(qualified));
        long uncertain=product();ai.finish(processing("PRODUCT",uncertain),approve(.84,true));assertEquals("PENDING",productStatus(uncertain));
        assertTrue(job("PRODUCT",uncertain).get("reason").toString().contains("84.0%低于本次自动通过门槛85.0%"));
        long unread=product();ai.finish(processing("PRODUCT",unread),approve(.99,false));assertEquals("PENDING",productStatus(unread));
    }
    @Test void legacyTechnicalFailureIsNormalizedForDisplayWithoutRewritingAudit() {
        long pid=product();var saved=job("PRODUCT",pid);
        db.update("UPDATE ai_review_jobs SET decision='HUMAN',confidence=0,reason='置信度未达到自动通过阈值；图片未确认；AI建议人工复查。AI返回结果无效，请人工复查' WHERE id=?",saved.get("id"));
        var result=(java.util.List<java.util.Map<String,Object>>)ai.dashboard(admin,"PRODUCT").get("items");
        var shown=result.stream().filter(row->((Number)row.get("id")).longValue()==((Number)saved.get("id")).longValue()).findFirst().orElseThrow();
        assertEquals("ERROR",shown.get("decision"));assertNull(shown.get("confidence"));assertEquals("AI返回结果无效，请人工复查",shown.get("reason"));
        assertEquals("HUMAN",job("PRODUCT",pid).get("decision"));
    }
    @Test void rejectIsOnlyAdviceAndNeverAutomaticallyRejectsProduct() {
        long pid=product();ai.finish(processing("PRODUCT",pid),new DeepSeekReviewer.Verdict("REJECT",.99,"图文内容不一致",true));
        assertEquals("PENDING",productStatus(pid));assertEquals("HUMAN",job("PRODUCT",pid).get("state"));
        assertEquals("REJECT",job("PRODUCT",pid).get("decision"));
    }
    @Test void expiredContentCannotBePublished() {
        long pid=product();db.update("UPDATE products SET supply_date=DATE_SUB(CURRENT_DATE,INTERVAL 1 DAY) WHERE id=?",pid);
        ai.enqueue("PRODUCT",pid);ai.finish(processing("PRODUCT",pid),approve(.99,true));
        assertEquals("PENDING",productStatus(pid));assertTrue(job("PRODUCT",pid).get("reason").toString().contains("截止日期"));
    }
    @Test void changedContentAndLateResultsCannotOverwriteResubmission() {
        long pid=product();var old=processing("PRODUCT",pid);
        var values=input();values.put("name","修改后的苹果");products.save(farmer,pid,values);
        ai.finish(old,approve(.99,true));
        assertEquals("PENDING",productStatus(pid));
        assertEquals("STALE",db.queryForObject("SELECT state FROM ai_review_jobs WHERE id=?",String.class,old.get("id")));
        assertNotEquals(old.get("id"),job("PRODUCT",pid).get("id"));
    }
    @Test void humanDecisionWinsAndPreservesAiAdvice() {
        long pid=product();var old=processing("PRODUCT",pid);
        db.update("UPDATE ai_review_jobs SET reason='原AI建议' WHERE id=?",old.get("id"));
        products.review(admin,pid,params("result","REJECTED","comment","管理员确认图片不符"));
        ai.finish(old,approve(.99,true));
        assertEquals("REJECTED",productStatus(pid));
        assertEquals("STALE",job("PRODUCT",pid).get("state"));assertTrue(job("PRODUCT",pid).get("reason").toString().contains("原AI建议"));
    }
    @Test void withdrawCancelsQueuedWork() {
        long pid=product();var old=processing("PRODUCT",pid);products.status(farmer,pid,"WITHDRAWN");
        ai.finish(old,approve(.99,true));assertEquals("WITHDRAWN",productStatus(pid));assertEquals("STALE",job("PRODUCT",pid).get("state"));
    }
    @Test void retryIsAuthorizedDeduplicatedAndForbiddenAfterReview()throws Exception {
        long pid=product();when(reviewer.ready()).thenReturn(true);
        String endpoint="/api/admin/ai-reviews/"+pid+"/retry?kind=PRODUCT";
        mvc.perform(post(endpoint).session(farmerSession)).andExpect(status().isForbidden());
        mvc.perform(post(endpoint).session(adminSession)).andExpect(status().isOk());
        mvc.perform(post(endpoint).session(adminSession)).andExpect(status().isBadRequest());
        assertEquals("QUEUED",job("PRODUCT",pid).get("state"));
        products.review(admin,pid,params("result","APPROVED","comment","确认通过"));
        mvc.perform(post(endpoint).session(adminSession)).andExpect(status().isBadRequest());
    }
    @Test void bulkDoesNotRebillAlreadyAnalyzedHumanCases() {
        long pid=product();ai.finish(processing("PRODUCT",pid),approve(.5,false));
        when(reviewer.ready()).thenReturn(true);ai.queuePending(admin,"PRODUCT");
        assertEquals("HUMAN",job("PRODUCT",pid).get("state"));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM ai_review_jobs WHERE kind='PRODUCT' AND target_id=?",Integer.class,pid));
    }
    @Test void inspectAndSummaryAreRestrictedToAdmins()throws Exception {
        long pid=product();
        mvc.perform(get("/api/admin/ai-reviews/"+pid).param("kind","PRODUCT").session(farmerSession)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/ai-reviews/"+pid).param("kind","PRODUCT").session(adminSession)).andExpect(status().isOk())
            .andExpect(jsonPath("$.snapshot.name").value("AI测试苹果")).andExpect(jsonPath("$.history[0].policy_version").value("agri-v3-t95"));
        mvc.perform(get("/api/admin/ai-reviews").param("kind","PRODUCT").session(adminSession)).andExpect(status().isOk()).andExpect(jsonPath("$.summary.pending").isNumber());
        mvc.perform(get("/api/admin/ai-reviews").param("kind","invalid").session(adminSession)).andExpect(status().isBadRequest());
    }
    @Test void demandDoesNotRequireImageAndCloseCancelsJobs() {
        var input=params("name","采购苹果","category_id",1,"quantity",100,"unit","斤","deadline",LocalDate.now().plusDays(3).toString(),"description","采购新鲜苹果","delivery_region","湖南长沙");
        long first=market.demand(buyer,input);ai.finish(processing("DEMAND",first),approve(.99,false));
        assertEquals("APPROVED",db.queryForObject("SELECT status FROM marketplace_demands WHERE id=?",String.class,first));
        long second=market.demand(buyer,input);var old=processing("DEMAND",second);market.closeDemand(buyer,second);ai.finish(old,approve(.99,false));
        assertEquals("CLOSED",db.queryForObject("SELECT status FROM marketplace_demands WHERE id=?",String.class,second));assertEquals("STALE",job("DEMAND",second).get("state"));
    }
}
