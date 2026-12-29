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
    @Test void timeoutAndInvalidOutputHaveActionableSafeMessages() {
        assertTrue(DeepSeekReviewer.failureReason(new java.net.http.HttpTimeoutException("secret")).contains("超时"));
        String reason=DeepSeekReviewer.failureReason(new IllegalArgumentException("secret"));
        assertTrue(reason.contains("结果无效"));assertFalse(reason.contains("secret"));
    }
    @Test void confidenceThresholdHasConservativeBounds() {
        var reviewer=new DeepSeekReviewer(json);
        reviewer.threshold=.1;assertEquals(.9,reviewer.threshold());
        reviewer.threshold=Double.NaN;assertEquals(1,reviewer.threshold());
    }
}
