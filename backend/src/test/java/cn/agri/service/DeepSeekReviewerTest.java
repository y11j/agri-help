package cn.agri.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeepSeekReviewerTest {
    final ObjectMapper json=new ObjectMapper();
    @Test void imageClaimRequiresAnActuallySentImage()throws Exception {
        String result="{\"decision\":\"APPROVE\",\"confidence\":0.99,\"reason\":\"图文相符\",\"image_checked\":true}";
        assertFalse(DeepSeekReviewer.parse(json,result,false).imageChecked());
        assertTrue(DeepSeekReviewer.parse(json,result,true).imageChecked());
    }
    @Test void malformedModelResponsesAreRejected() {
        for(String content:new String[]{"null","[]","```json\n{}\n```","{}","{} {}",
            "{\"decision\":\"APPROVE\",\"confidence\":0.99,\"reason\":123,\"image_checked\":true}",
            "{\"decision\":\"APPROVE\",\"confidence\":1.1,\"reason\":\"一致\",\"image_checked\":true}",
            "{\"decision\":\"APPROVE\",\"confidence\":\"0.99\",\"reason\":\"一致\",\"image_checked\":true}",
            "{\"decision\":\"APPROVE\",\"confidence\":0.99,\"reason\":\"\",\"image_checked\":true}"}) {
            assertThrows(Exception.class,()->DeepSeekReviewer.parse(json,content,true));
        }
    }
    @Test void codeFenceCanBeRemovedButTrailingObjectsRemainInvalid()throws Exception {
        String object="{\"decision\":\"APPROVE\",\"confidence\":0.93,\"reason\":\"图文一致\",\"image_checked\":true}";
        assertEquals(.93,DeepSeekReviewer.parse(json,"```json\n"+object+"\n```",true).confidence());
        assertThrows(Exception.class,()->DeepSeekReviewer.parse(json,object+" {}",true));
    }
    @Test void technicalFailureHasNoInventedScoreAndExplainsRetry() {
        var failure=new DeepSeekReviewer.Verdict("ERROR",null,"服务失败",false);
        assertNull(failure.confidence());
        assertTrue(DeepSeekReviewer.failureReason(new DeepSeekReviewer.InvalidReply("模型返回空内容")).contains("已重试一次"));
    }
    @Test void timeoutAndInvalidOutputHaveActionableSafeMessages() {
        assertTrue(DeepSeekReviewer.failureReason(new java.net.http.HttpTimeoutException("secret")).contains("超时"));
        String reason=DeepSeekReviewer.failureReason(new IllegalArgumentException("secret"));
        assertTrue(reason.contains("结果无效"));assertFalse(reason.contains("secret"));
    }
    @Test void malformedOutputRetriesOnceAndThenReturnsValidDecision()throws Exception {
        var http=org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        var response=org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(response.statusCode()).thenReturn(200);
        String valid="{\"decision\":\"APPROVE\",\"confidence\":0.93,\"reason\":\"内容一致\",\"image_checked\":false}";
        String first=json.writeValueAsString(java.util.Map.of("choices",java.util.List.of(java.util.Map.of("finish_reason","stop","message",java.util.Map.of("content"," ")))));
        String second=json.writeValueAsString(java.util.Map.of("choices",java.util.List.of(java.util.Map.of("finish_reason","stop","message",java.util.Map.of("content",valid)))));
        org.mockito.Mockito.when(response.body()).thenReturn(new java.io.ByteArrayInputStream(first.getBytes(java.nio.charset.StandardCharsets.UTF_8)),new java.io.ByteArrayInputStream(second.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        org.mockito.Mockito.when(http.send(org.mockito.ArgumentMatchers.any(java.net.http.HttpRequest.class),org.mockito.ArgumentMatchers.any(java.net.http.HttpResponse.BodyHandler.class))).thenReturn(response);
        var reviewer=new DeepSeekReviewer(json,http);reviewer.enabled=true;reviewer.key="test-key";reviewer.model="test";
        assertEquals("APPROVE",reviewer.review("DEMAND","{}").decision());
        org.mockito.Mockito.verify(http,org.mockito.Mockito.times(2)).send(org.mockito.ArgumentMatchers.any(java.net.http.HttpRequest.class),org.mockito.ArgumentMatchers.any(java.net.http.HttpResponse.BodyHandler.class));
    }
    @Test void authenticationFailureIsNotRetried()throws Exception {
        var http=org.mockito.Mockito.mock(java.net.http.HttpClient.class);var response=org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(response.statusCode()).thenReturn(401);org.mockito.Mockito.when(response.body()).thenReturn(new java.io.ByteArrayInputStream(new byte[0]));
        org.mockito.Mockito.when(http.send(org.mockito.ArgumentMatchers.any(java.net.http.HttpRequest.class),org.mockito.ArgumentMatchers.any(java.net.http.HttpResponse.BodyHandler.class))).thenReturn(response);
        var reviewer=new DeepSeekReviewer(json,http);reviewer.enabled=true;reviewer.key="test-key";reviewer.model="test";
        Exception error=assertThrows(Exception.class,()->reviewer.review("DEMAND","{}"));assertTrue(DeepSeekReviewer.failureReason(error).contains("身份认证"));
        org.mockito.Mockito.verify(http,org.mockito.Mockito.times(1)).send(org.mockito.ArgumentMatchers.any(java.net.http.HttpRequest.class),org.mockito.ArgumentMatchers.any(java.net.http.HttpResponse.BodyHandler.class));
    }
    @Test void confidenceThresholdHasConservativeBounds() {
        var reviewer=new DeepSeekReviewer(json);
        reviewer.threshold=.1;assertEquals(.85,reviewer.threshold());
        reviewer.threshold=Double.NaN;assertEquals(1,reviewer.threshold());
    }
}
