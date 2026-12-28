package cn.agri.web;

import cn.agri.service.*;
import cn.agri.common.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static cn.agri.common.Rules.*;

@Component
public class ChatSocketHandler extends TextWebSocketHandler {
    private final MarketplaceService market;
    private final UserService users;
    private final ObjectMapper json;
    private final Map<String,WebSocketSession> sessions=new ConcurrentHashMap<>();
    private final Map<String,Long> seen=new ConcurrentHashMap<>();
    public ChatSocketHandler(MarketplaceService market,UserService users,ObjectMapper json) { this.market=market;this.users=users;this.json=json; }
    private Map<String,Object> actor(WebSocketSession s) {
        HttpSession http=(HttpSession)s.getAttributes().get("httpSession");
        Object uid=http.getAttribute("uid");
        allowed(uid instanceof Number && uid.equals(s.getAttributes().get("uid")));
        var actor=users.current(((Number)uid).longValue());
        allowed(List.of("FARMER","BUYER").contains(actor.get("role")));
        return actor;
    }
    @Override public void afterConnectionEstablished(WebSocketSession s) throws Exception {
        s.setTextMessageSizeLimit(8192);actor(s);sessions.put(s.getId(),new ConcurrentWebSocketSessionDecorator(s,5000,65536));seen.put(s.getId(),System.currentTimeMillis());
        send(s,params("type","ready"));
    }
    @Override protected void handleTextMessage(WebSocketSession s,TextMessage text) throws Exception {
        String requestId="";
        try {
            var user=actor(s);seen.put(s.getId(),System.currentTimeMillis());
            Map<?,?> input=json.readValue(text.getPayload(),Map.class);
            requestId=Objects.toString(input.get("request_id"),"");check(requestId.length()<=80,"请求编号过长");
            String type=Objects.toString(input.get("type"),"");
            if(type.equals("ping")) { send(s,params("type","pong"));return; }
            check(type.equals("message"),"消息类型无效");
            Object peer=input.get("peer_id");check(peer!=null && peer.toString().matches("[1-9][0-9]{0,17}"),"联系人无效");
            var body=params("body",input.get("body"),"product_id",input.get("product_id"));
            var saved=market.message(user,Long.parseLong(peer.toString()),body);
            send(s,params("type","ack","request_id",requestId,"message",saved));
        } catch(BusinessException e) {
            send(s,params("type","error","request_id",requestId,"message",e.getMessage()));
        } catch(IllegalStateException e) { close(s); }
        catch(Exception e) { send(s,params("type","error","request_id",requestId,"message","消息发送失败，请重新连接后核对聊天记录")); }
    }
    @TransactionalEventListener
    public void committed(ChatMessageEvent event) {
        var m=event.message();
        for(var s:sessions.values()) {
            long uid=((Number)s.getAttributes().get("uid")).longValue();
            if(uid==id(m,"sender_id") || uid==id(m,"recipient_id")) {
                try { actor(s);send(s,params("type","message","message",m)); } catch(Exception e) { close(s); }
            }
        }
    }
    private void send(WebSocketSession s,Map<String,Object> value) throws Exception {
        WebSocketSession connection=sessions.getOrDefault(s.getId(),s);
        if(connection.isOpen()) connection.sendMessage(new TextMessage(json.writeValueAsString(value)));
    }
    private void close(WebSocketSession s) { try { s.close(CloseStatus.POLICY_VIOLATION); }catch(Exception ignored){} sessions.remove(s.getId());seen.remove(s.getId()); }
    @Scheduled(fixedDelay=30000) public void expire() {
        for(var s:sessions.values()) {
            try { if(System.currentTimeMillis()-seen.getOrDefault(s.getId(),0L)>90000)close(s);else actor(s); }
            catch(Exception e){close(s);}
        }
    }
    @Override public void afterConnectionClosed(WebSocketSession s,CloseStatus status) { sessions.remove(s.getId());seen.remove(s.getId()); }
    @Override public void handleTransportError(WebSocketSession s,Throwable exception) {close(s);}
}
