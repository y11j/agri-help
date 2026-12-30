package cn.agri.controller;

import cn.agri.service.*;
import cn.agri.web.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import static cn.agri.common.Rules.*;

@RestController
@RequestMapping("/api")
public class MarketplaceController {
    private final MarketplaceService market;
    private final MarketplaceProfiles profiles;
    private final MarketplaceInbox inbox;
    private final SessionUser session;
    private final ChatUnreadService chatUnread;

    public MarketplaceController(MarketplaceService market, MarketplaceProfiles profiles, MarketplaceInbox inbox, SessionUser session,ChatUnreadService chatUnread) {
        this.market = market;
        this.profiles = profiles;
        this.inbox = inbox;
        this.session = session;
        this.chatUnread=chatUnread;
    }

    @GetMapping("/market/average")
    public Object average(@RequestParam String name, @RequestParam String unit, @RequestParam(required=false) Long exclude) {
        return market.average(name, unit, exclude);
    }

    @GetMapping("/market/distribution")
    public Object distribution() {
        return profiles.distribution();
    }

    @GetMapping("/farmers/{farmer}")
    public Object farmer(@PathVariable long farmer) {
        return market.farmer(farmer);
    }

    @GetMapping("/market/farmers")
    public Object farmers(@RequestParam String province, @RequestParam(defaultValue="") String city, @RequestParam(defaultValue="1") int page) {
        return profiles.farmers(province, city, page);
    }

    @PostMapping("/farmers/posts")
    public void post(@RequestBody Map<String, Object> input, HttpServletRequest request) {
        market.post(session.require(request), input);
    }

    @GetMapping("/demands")
    public Object demands(@RequestParam(defaultValue="public") String scope,
                          @RequestParam(defaultValue="") String keyword,
                          @RequestParam(defaultValue="0") long category_id,
                          @RequestParam(defaultValue="") String delivery_region,
                          @RequestParam(defaultValue="") String since,
                          @RequestParam(defaultValue="") String status,
                          @RequestParam(defaultValue="9223372036854775807") long before, HttpServletRequest request) {
        return market.demands(session.get(request, false), scope, before, keyword, category_id, delivery_region, since, status);
    }

    @PostMapping("/demands")
    public Object demand(@RequestBody Map<String, Object> input, HttpServletRequest request) {
        return params("id", market.demand(session.require(request), input));
    }

    @GetMapping("/demands/{demand}")
    public Object demandDetail(@PathVariable long demand, HttpServletRequest request) {
        return market.demandDetail(session.get(request, false), demand);
    }

    @PutMapping("/demands/{demand}")
    public void editDemand(@PathVariable long demand,@RequestBody Map<String,Object> input,HttpServletRequest request) {
        market.editDemand(session.require(request),demand,input);
    }

    @PostMapping("/demands/{demand}/close")
    public void closeDemand(@PathVariable long demand,HttpServletRequest request) {
        market.closeDemand(session.require(request),demand);
    }

    @PostMapping("/demands/{demand}/review")
    public void review(@PathVariable long demand, @RequestBody Map<String, Object> input, HttpServletRequest request) {
        market.reviewDemand(session.require(request), demand, input);
    }

    @GetMapping("/inbox")
    public Object inbox(@RequestParam(defaultValue="9223372036854775807") long before, HttpServletRequest request) {
        long uid = id(session.require(request), "id");
        return params("items", inbox.list(uid, before), "unread", inbox.unread(uid));
    }

    @PostMapping("/inbox/{message}/read")
    public void read(@PathVariable long message, HttpServletRequest request) {
        inbox.read(id(session.require(request), "id"), message);
    }

    @PostMapping("/inbox/read-all")
    public void readAll(HttpServletRequest request) {
        inbox.readAll(id(session.require(request), "id"));
    }

    @GetMapping("/chats")
    public Object chats(HttpServletRequest request) {
        return market.conversations(session.require(request));
    }

    @GetMapping("/chats/unread")
    public Object chatUnread(HttpServletRequest request) {return chatUnread.unread(session.require(request));}

    @PostMapping("/chats/{peer}/read")
    public void readChat(@PathVariable long peer,@RequestBody Map<String,Object> input,HttpServletRequest request) {
        chatUnread.read(session.require(request),peer,Long.parseLong(text(input,"through",19)));
    }

    @GetMapping("/chats/{peer}")
    public Object messages(@PathVariable long peer, @RequestParam(defaultValue="9223372036854775807") long before,
                           HttpServletRequest request) {
        return market.messages(session.require(request), peer, before);
    }

    @GetMapping("/chats/sync")
    public Object sync(@RequestParam(defaultValue="0") long after,HttpServletRequest request) {
        return market.syncMessages(session.require(request),after);
    }

    @PostMapping("/chats/{peer}")
    public Object message(@PathVariable long peer, @RequestBody Map<String, Object> input, HttpServletRequest request) {
        return market.message(session.require(request), peer, input);
    }

    @GetMapping("/chats/{peer}/products")
    public Object chatProducts(@PathVariable long peer, @RequestParam(defaultValue="") String name,
                               HttpServletRequest request) {
        return market.shareableProducts(session.require(request), peer, name);
    }
}
