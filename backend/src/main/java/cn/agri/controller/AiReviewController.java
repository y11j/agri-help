package cn.agri.controller;
import cn.agri.service.AiReviewService;
import cn.agri.web.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import static cn.agri.common.Rules.params;

@RestController
@RequestMapping("/api/admin/ai-reviews")
public class AiReviewController {
    private final AiReviewService ai;private final SessionUser session;
    public AiReviewController(AiReviewService ai,SessionUser session){this.ai=ai;this.session=session;}
    @GetMapping public Object status(@RequestParam String kind,HttpServletRequest request){return ai.dashboard(session.require(request),kind);}
    @PostMapping("/queue") public Object queue(@RequestParam String kind,HttpServletRequest request){return params("count",ai.queuePending(session.require(request),kind));}
    @PostMapping("/{target}/retry") public void retry(@PathVariable long target,@RequestParam String kind,HttpServletRequest request){ai.retry(session.require(request),kind,target);}
    @GetMapping("/{target}") public Object inspect(@PathVariable long target,@RequestParam String kind,HttpServletRequest request){return ai.inspect(session.require(request),kind,target);}
}
