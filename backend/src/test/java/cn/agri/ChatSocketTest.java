package cn.agri;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static cn.agri.common.Rules.*;

/** Real HTTP handshake and duplex sockets; only UUID-named fixtures are removed. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChatSocketTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    final List<Long> accounts=new ArrayList<>();
    final List<WebSocket> sockets=new ArrayList<>();
    String base() {return "http://127.0.0.1:"+port;}
    record Client(long id,HttpClient http) {}
    Client account(String role) throws Exception {
        String username="socket"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        db.update("INSERT INTO users(username,password,name,phone,role) VALUES (?,?,?,?,?)",username,Passwords.hash("Demo123456"),"实时测试","13800138000",role);
        long uid=db.queryForObject("SELECT id FROM users WHERE username=?",Long.class,username);accounts.add(uid);
        var http=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();
        assertEquals(200,request(http,"/api/auth/login","POST",params("username",username,"password","Demo123456")).statusCode());
        return new Client(uid,http);
    }
    HttpResponse<String> request(HttpClient http,String path,String method,Object body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base()+path)).timeout(Duration.ofSeconds(10)).header("Content-Type","application/json")
            .method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
    }
    class Listener implements WebSocket.Listener {
        final BlockingQueue<Map<String,Object>> messages=new LinkedBlockingQueue<>();
        final StringBuilder partial=new StringBuilder();
        public CompletionStage<?> onText(WebSocket socket,CharSequence text,boolean last) {
            partial.append(text);
            if(last) {try {messages.add(json.readValue(partial.toString(),Map.class));}catch(Exception e){throw new RuntimeException(e);}partial.setLength(0);}
            socket.request(1);return CompletableFuture.completedFuture(null);
        }
        Map<String,Object> next(String type) throws Exception {
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
            while(System.nanoTime()<end) {
                var value=messages.poll(1,TimeUnit.SECONDS);
                if(value!=null && type.equals(value.get("type")))return value;
            }
            throw new AssertionError("Expected socket event: "+type);
        }
    }
    WebSocket connect(Client client,Listener listener) throws Exception {
        var socket=client.http.newWebSocketBuilder().header("Origin","http://127.0.0.1:5173").connectTimeout(Duration.ofSeconds(5))
            .buildAsync(URI.create("ws://127.0.0.1:"+port+"/api/ws/chat"),listener).get(8,TimeUnit.SECONDS);
        sockets.add(socket);listener.next("ready");return socket;
    }
    @AfterEach void cleanup() {
        sockets.forEach(WebSocket::abort);
        for(long uid:accounts) {
            db.update("DELETE FROM marketplace_messages WHERE sender_id=? OR recipient_id=?",uid,uid);
            db.update("DELETE FROM marketplace_inbox WHERE recipient_id=?",uid);
            db.update("DELETE FROM marketplace_profiles WHERE user_id=?",uid);
            db.update("DELETE FROM users WHERE id=?",uid);
        }
    }
    @Test void authenticatedDuplexHeartbeatOfflineSyncAndPrivacy() throws Exception {
        Client farmer=account("FARMER"),buyer=account("BUYER"),stranger=account("BUYER");
        assertThrows(Exception.class,()->HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create("ws://127.0.0.1:"+port+"/api/ws/chat"),new Listener()).get(5,TimeUnit.SECONDS));
        assertThrows(Exception.class,()->buyer.http.newWebSocketBuilder().header("Origin","https://untrusted.example").buildAsync(URI.create("ws://127.0.0.1:"+port+"/api/ws/chat"),new Listener()).get(5,TimeUnit.SECONDS));
        Listener fl=new Listener(),bl=new Listener(),sl=new Listener();
        WebSocket fs=connect(farmer,fl),bs=connect(buyer,bl);connect(stranger,sl);
        bs.sendText("{\"type\":\"ping\"}",true).get();bl.next("pong");
        bs.sendText(json.writeValueAsString(params("type","message","request_id","first","peer_id",farmer.id,"body","实时到达")),true).get();
        Map<?,?> delivered=(Map<?,?>)fl.next("message").get("message");
        assertEquals("实时到达",delivered.get("body"));bl.next("ack");
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM marketplace_messages WHERE sender_id=? AND recipient_id=?",Integer.class,buyer.id,farmer.id));
        assertNull(sl.messages.poll(200,TimeUnit.MILLISECONDS));
        long cursor=((Number)delivered.get("id")).longValue();
        bs.sendClose(WebSocket.NORMAL_CLOSURE,"offline").get();
        var saved=request(farmer.http,"/api/chats/"+buyer.id,"POST",params("body","离线期间消息"));assertEquals(200,saved.statusCode());
        var sync=request(buyer.http,"/api/chats/sync?after="+cursor,"GET",null);assertEquals(200,sync.statusCode());
        List<?> missed=json.readValue(sync.body(),List.class);assertEquals(1,missed.size());assertEquals("离线期间消息",((Map<?,?>)missed.get(0)).get("body"));
        assertEquals("[]",request(stranger.http,"/api/chats/sync","GET",null).body());
        Listener reconnect=new Listener();WebSocket reconnected=connect(buyer,reconnect);
        reconnected.sendText("{\"type\":\"ping\"}",true).get();reconnect.next("pong");
        reconnected.sendText(json.writeValueAsString(params("type","message","request_id","bad","peer_id",stranger.id,"body","越权")),true).get();
        assertEquals("bad",reconnect.next("error").get("request_id"));
        assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM marketplace_messages WHERE sender_id=? OR recipient_id=?",Integer.class,buyer.id,buyer.id));
        assertEquals(200,request(buyer.http,"/api/auth/logout","POST",Map.of()).statusCode());
        reconnected.sendText("{\"type\":\"ping\"}",true).get();
        assertNull(reconnect.messages.poll(250,TimeUnit.MILLISECONDS));
    }
}
