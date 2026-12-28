package cn.agri.web;

import cn.agri.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.*;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.server.HandshakeInterceptor;
import java.util.*;

@Configuration
@EnableWebSocket
@EnableScheduling
public class ChatSocketConfig implements WebSocketConfigurer {
    private final ChatSocketHandler handler;
    private final UserService users;
    private final String[] origins;
    public ChatSocketConfig(ChatSocketHandler handler,UserService users,
        @Value("${app.websocket.origins:http://127.0.0.1:5173,http://localhost:5173,http://127.0.0.1:8080,http://localhost:8080}") String[] origins) {
        this.handler=handler;this.users=users;this.origins=origins;
    }
    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler,"/api/ws/chat").setAllowedOrigins(origins).addInterceptors(new HandshakeInterceptor() {
            public boolean beforeHandshake(ServerHttpRequest request,ServerHttpResponse response,WebSocketHandler h,Map<String,Object> attrs) {
                try {
                    HttpSession session=request instanceof ServletServerHttpRequest servlet ? servlet.getServletRequest().getSession(false):null;
                    Object value=session==null?null:session.getAttribute("uid");
                    if(!(value instanceof Number)) { response.setStatusCode(HttpStatus.UNAUTHORIZED);return false; }
                    var user=users.current(((Number)value).longValue());
                    if(!List.of("FARMER","BUYER").contains(user.get("role"))) { response.setStatusCode(HttpStatus.FORBIDDEN);return false; }
                    attrs.put("httpSession",session);attrs.put("uid",value);return true;
                } catch(Exception failure) {response.setStatusCode(HttpStatus.UNAUTHORIZED);return false;}
            }
            public void afterHandshake(ServerHttpRequest req,ServerHttpResponse res,WebSocketHandler h,Exception e) {}
        });
    }
}
