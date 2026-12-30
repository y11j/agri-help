package cn.agri;
import cn.agri.mapper.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.time.LocalDate;
import static cn.agri.common.Rules.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
/** Real MySQL tests; every test transaction is rolled back, leaving seed/user data intact. */
@SpringBootTest @AutoConfigureMockMvc @Transactional
class WorkflowTest {
 @Autowired cn.agri.service.RecommendationService recommendations;
 @Autowired org.mybatis.spring.SqlSessionTemplate sqlSession;
 @Autowired org.springframework.jdbc.core.JdbcTemplate db;
 @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired UserMapper users;@Autowired ProductMapper products;@Autowired ConnectionMapper applications;
 Map<String,Object> farmer,buyer,admin,other;MockHttpSession fs,bs,as,os;
 Map<String,Object> account(String role)throws Exception{Map<String,Object> m=params("username","t"+UUID.randomUUID().toString().replace("-","").substring(0,16),"password",Passwords.hash("Demo123456"),"name","测试"+role,"phone","13800138000","role",role);users.insert(m);return m;}
 MockHttpSession login(Map<String,Object> u)throws Exception{return (MockHttpSession)mvc.perform(post("/api/auth/login").contentType("application/json").content(json.writeValueAsString(params("username",u.get("username"),"password","Demo123456")))).andExpect(status().isOk()).andReturn().getRequest().getSession();}
 @BeforeEach void setup()throws Exception{farmer=account("FARMER");buyer=account("BUYER");admin=account("ADMIN");other=account("FARMER");fs=login(farmer);bs=login(buyer);as=login(admin);os=login(other);}
 @Test void shareableSearchDistinguishesSameNameProducts()throws Exception{
  Map<String,Object> first=product();first.put("name","土豆");first.put("origin","青海西宁");long one=create(first);review(one,"APPROVED");
  Map<String,Object> second=product();second.put("name","土豆");second.put("origin","青海海东");second.put("price",4);long two=create(second);review(two,"APPROVED");
  Map<String,Object> outsider=product();outsider.put("name","土豆");
  long outsiderId=((Number)json.readValue(mvc.perform(post("/api/products").session(os).contentType("application/json").content(json.writeValueAsString(outsider))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();review(outsiderId,"APPROVED");
  String endpoint="/api/chats/"+farmer.get("id")+"/products";
  mvc.perform(get(endpoint).session(bs).param("name","土豆")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
   .andExpect(jsonPath("$[0].id").value(two)).andExpect(jsonPath("$[0].origin").value("青海海东"))
   .andExpect(jsonPath("$[0].image").value("/demo/fruit.svg")).andExpect(jsonPath("$[1].id").value(one));
  mvc.perform(get(endpoint).session(bs).param("name"," 土豆 ")).andExpect(jsonPath("$.length()").value(2));
  mvc.perform(get(endpoint).session(bs).param("name","不存在")).andExpect(jsonPath("$.length()").value(0));
  mvc.perform(post("/api/chats/"+farmer.get("id")).session(bs).contentType("application/json").content(json.writeValueAsString(params("body","","product_id",two))))
   .andExpect(status().isOk()).andExpect(jsonPath("$.product_origin").value("青海海东")).andExpect(jsonPath("$.product_image").value("/demo/fruit.svg"));
  mvc.perform(get("/api/chats/"+farmer.get("id")).session(bs)).andExpect(jsonPath("$[0].product_id").value(two)).andExpect(jsonPath("$[0].price").value(4));
 }
 @Test void orderIdentityRemainsStableAfterProductChanges()throws Exception{
  Map<String,Object> p=product();long pid=create(p);review(pid,"APPROVED");
  long aid=((Number)json.readValue(mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json")
    .content(json.writeValueAsString(params("quantity",10,"note","快照测试","phone","13800138000","recipient_name","张三","shipping_address","湖南省长沙市岳麓区测试路1号"))))
    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();
  db.update("UPDATE products SET name='修改后的名称',price=99,unit='箱',origin='修改后的产地',image='/demo/grain.svg' WHERE id=?",pid);
  db.update("UPDATE users SET name='改名农户' WHERE id=?",farmer.get("id"));
  db.update("UPDATE users SET name='改名采购方' WHERE id=?",buyer.get("id"));
  var saved=applications.findById(params("id",aid));
  assertEquals(p.get("name"),saved.get("product_name"));assertEquals("斤",saved.get("unit"));
  assertEquals(0,new java.math.BigDecimal("2.5").compareTo((java.math.BigDecimal)saved.get("unit_price")));
  assertEquals("湖南长沙",saved.get("product_origin"));assertEquals("/demo/fruit.svg",saved.get("product_image"));
  assertEquals("测试FARMER",saved.get("farmer_name"));assertEquals("测试BUYER",saved.get("buyer_name"));
  assertEquals(10,((Number)saved.get("quantity")).intValue());assertEquals(1,((Number)saved.get("snapshot_version")).intValue());
  mvc.perform(get("/api/applications").session(bs)).andExpect(jsonPath("$[0].product_name").value(p.get("name")))
   .andExpect(jsonPath("$[0].product_image").value("/demo/fruit.svg"));
  db.update("UPDATE applications SET snapshot_version=0,snapshot_name=NULL,snapshot_image=NULL,snapshot_origin=NULL,snapshot_unit=NULL,snapshot_price=NULL,snapshot_farmer=NULL,snapshot_buyer=NULL WHERE id=?",aid);
  sqlSession.clearCache();
  var legacy=applications.findById(params("id",aid));assertEquals("修改后的名称",legacy.get("product_name"));assertEquals(0,((Number)legacy.get("snapshot_version")).intValue());
 }
 @Test void farmPostImagesPersistAndValidate()throws Exception{
  var bytes=new java.io.ByteArrayOutputStream();
  javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",bytes);
  var file=new org.springframework.mock.web.MockMultipartFile("file","farm.png","image/png",bytes.toByteArray());
  String url=json.readValue(mvc.perform(multipart("/api/uploads").file(file).session(fs)).andExpect(status().isOk())
    .andReturn().getResponse().getContentAsString(),Map.class).get("url").toString();
  try{
   String content=json.writeValueAsString(params("body","采收记录","images",List.of(url)));
   mvc.perform(post("/api/farmers/posts").session(bs).contentType("application/json").content(content)).andExpect(status().isForbidden());
   mvc.perform(post("/api/farmers/posts").session(fs).contentType("application/json").content(content)).andExpect(status().isOk());
   mvc.perform(get("/api/farmers/"+farmer.get("id"))).andExpect(jsonPath("$.posts[0].body").value("采收记录"))
    .andExpect(jsonPath("$.posts[0].images[0]").value(url));
   mvc.perform(post("/api/farmers/posts").session(fs).contentType("application/json")
    .content(json.writeValueAsString(params("body","","images",List.of(url))))).andExpect(status().isOk());
   mvc.perform(post("/api/farmers/posts").session(fs).contentType("application/json").content("{\"body\":\"\"}")).andExpect(status().isBadRequest());
   for(Object invalid:List.of(List.of("https://example.com/a.png"),List.of("/uploads/"+UUID.randomUUID()+".png"),Collections.nCopies(10,url),"bad")){
    mvc.perform(post("/api/farmers/posts").session(fs).contentType("application/json")
     .content(json.writeValueAsString(params("body","测试","images",invalid)))).andExpect(status().isBadRequest());
   }
   mvc.perform(post("/api/farmers/posts").session(fs).contentType("application/json").content("{\"body\":\"纯文字动态\"}")).andExpect(status().isOk());
   mvc.perform(get("/api/farmers/"+farmer.get("id"))).andExpect(jsonPath("$.posts[0].images.length()").value(0));
  }finally{java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(url.substring(1)));}
 }
 Map<String,Object> product(){return params("name","测试农产品"+UUID.randomUUID().toString().substring(0,8),"category_id",1,"origin","湖南长沙","quantity",100,"price",2.5,"unit","斤","supply_start",LocalDate.now().toString(),"supply_date",LocalDate.now().plusDays(10).toString(),"image","/demo/fruit.svg","reason","集中上市，寻找渠道","phone","13800138000");}
 long create(Map<String,Object> p)throws Exception{return ((Number)json.readValue(mvc.perform(post("/api/products").session(fs).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();}
 void review(long pid,String result)throws Exception{mvc.perform(post("/api/products/"+pid+"/review").session(as).contentType("application/json").content(json.writeValueAsString(params("result",result,"comment","测试审核意见")))).andExpect(status().isOk());}
 void transition(long aid,MockHttpSession session,String status,int expected)throws Exception{var input=params("status",status);if(status.equals("REJECTED"))input.put("rejection_reason","暂时无法安排供货");mvc.perform(post("/api/applications/"+aid+"/status").session(session).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().is(expected));}
 @Test void avatarUploadPersistsForAllRolesAndAppearsInPublicProfilesAndChats()throws Exception{
  byte[] png=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");
  List<String> uploaded=new ArrayList<>();
  try {
   mvc.perform(get("/api/auth/me").session(bs)).andExpect(jsonPath("$.avatar").value(""));
   for(MockHttpSession session:List.of(fs,bs,as)) {
    var file=new org.springframework.mock.web.MockMultipartFile("file","avatar.png","image/png",png);
    var response=mvc.perform(multipart("/api/profile/avatar").file(file).session(session))
     .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    Map<String,Object> updated=json.readValue(response,Map.class);
    String url=updated.get("avatar").toString();uploaded.add(url);
    assertTrue(url.matches("/uploads/[a-f0-9-]+\\.png"));
    mvc.perform(get(url)).andExpect(status().isOk());
    mvc.perform(get("/api/auth/me").session(session)).andExpect(jsonPath("$.avatar").value(url));
    mvc.perform(put("/api/profile").session(session).contentType("application/json")
     .content(json.writeValueAsString(params("name",updated.get("name"),"phone",updated.get("phone")))))
     .andExpect(status().isOk()).andExpect(jsonPath("$.avatar").value(url));
   }
   mvc.perform(get("/api/farmers/"+farmer.get("id"))).andExpect(jsonPath("$.avatar").value(uploaded.get(0)));
   mvc.perform(post("/api/chats/"+buyer.get("id")).session(fs).contentType("application/json").content("{\"body\":\"头像测试\"}"))
    .andExpect(status().isOk());
   mvc.perform(get("/api/chats").session(bs)).andExpect(jsonPath("$[0].avatar").value(uploaded.get(0)));
   mvc.perform(get("/api/admin/users").session(as).param("keyword",buyer.get("username").toString()))
    .andExpect(jsonPath("$[0].avatar").value(uploaded.get(1)));
   mvc.perform(multipart("/api/uploads").file(new org.springframework.mock.web.MockMultipartFile("file","avatar.png","image/png",png)).session(bs))
    .andExpect(status().isForbidden());
  } finally { for(String url:uploaded)java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(url.substring(1))); }
 }
 @Test void avatarUploadRequiresLoginAndRejectsInvalidFiles()throws Exception{
  var bad=new org.springframework.mock.web.MockMultipartFile("file","fake.png","image/png","not an image".getBytes());
  mvc.perform(multipart("/api/profile/avatar").file(bad)).andExpect(status().isUnauthorized());
  mvc.perform(multipart("/api/profile/avatar").file(bad).session(bs)).andExpect(status().isBadRequest());
  mvc.perform(multipart("/api/profile/avatar").file(new org.springframework.mock.web.MockMultipartFile("file","large.png","image/png",new byte[3*1024*1024+1])).session(as))
   .andExpect(status().isBadRequest());
  mvc.perform(get("/api/auth/me").session(bs)).andExpect(jsonPath("$.avatar").value(""));
 }
 @Test void reviewQueuePrioritizesPendingBeforePagination()throws Exception{
  String name="审核排序"+UUID.randomUUID();
  List<Long> pending=new ArrayList<>();
  for(int i=0;i<10;i++){
   Map<String,Object> p=product();p.put("name",name);pending.add(create(p));
  }
  Map<String,Object> p=product();p.put("name",name);long approved=create(p);review(approved,"APPROVED");
  mvc.perform(get("/api/products").session(as).param("scope","admin").param("name",name))
   .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(11))
   .andExpect(jsonPath("$.items.length()").value(9))
   .andExpect(jsonPath("$.items[0].id").value(pending.get(9)))
   .andExpect(jsonPath("$.items[8].status").value("PENDING"));
  mvc.perform(get("/api/products").session(as).param("scope","admin").param("name",name).param("page","2"))
   .andExpect(jsonPath("$.items[0].status").value("PENDING"))
   .andExpect(jsonPath("$.items[1].id").value(approved));
  review(pending.get(9),"APPROVED");
  mvc.perform(get("/api/products").session(as).param("scope","admin").param("name",name))
   .andExpect(jsonPath("$.items[0].id").value(pending.get(8)))
   .andExpect(jsonPath("$.items[8].status").value("PENDING"));
  mvc.perform(get("/api/products").param("name",name).param("sort","newest"))
   .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].id").value(approved));
 }
 @Test void completeWorkflowAndPermissions()throws Exception{
  mvc.perform(get("/api/admin/stats")).andExpect(status().isUnauthorized());mvc.perform(get("/api/admin/stats").session(bs)).andExpect(status().isForbidden());
  Map<String,Object> p=product();p.put("quantity",-1);mvc.perform(post("/api/products").session(fs).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isBadRequest());p.put("quantity",100);long pid=create(p);
  mvc.perform(get("/api/products/"+pid)).andExpect(status().isBadRequest());
  mvc.perform(put("/api/products/"+pid).session(os).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isForbidden());
  mvc.perform(post("/api/products/"+pid+"/review").session(bs).contentType("application/json").content("{\"result\":\"APPROVED\",\"comment\":\"越权审核\"}")).andExpect(status().isForbidden());review(pid,"APPROVED");
  mvc.perform(get("/api/products").param("name",p.get("name").toString()).param("origin","长沙").param("category_id","1").param("min_price","2").param("max_price","3").param("since",LocalDate.now().toString())).andExpect(jsonPath("$.total").value(1));
  mvc.perform(get("/api/products?page=abc")).andExpect(status().isBadRequest());
  String input=json.writeValueAsString(params("quantity",20,"note","食堂采购","phone","13800138000","recipient_name","张三","shipping_address","湖南省长沙市岳麓区测试路1号"));
  long aid=((Number)json.readValue(mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(input)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();
  mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(input)).andExpect(status().isBadRequest());
  mvc.perform(put("/api/products/"+pid).session(fs).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isBadRequest());
  transition(aid,os,"WAITING_PAYMENT",403);
  transition(aid,bs,"WAITING_PAYMENT",400);
  transition(aid,fs,"WAITING_PAYMENT",200);
  transition(aid,bs,"COMPLETED",400);
  mvc.perform(get("/api/inbox").session(bs)).andExpect(jsonPath("$.items[0].target_id").value(aid));
  transition(aid,fs,"WAITING_SHIPMENT",400);
  transition(aid,bs,"WAITING_SHIPMENT",200);
  mvc.perform(get("/api/inbox").session(fs)).andExpect(jsonPath("$.items[0].target_id").value(aid));
  transition(aid,bs,"WAITING_RECEIPT",400);
  transition(aid,fs,"WAITING_RECEIPT",200);
  transition(aid,bs,"COMPLETED",200);
  transition(aid,fs,"CANCELLED",400);
  mvc.perform(post("/api/products/"+pid+"/status").session(fs).contentType("application/json").content("{\"status\":\"SOLD\"}")).andExpect(status().isOk());
  mvc.perform(get("/api/products").param("name",p.get("name").toString())).andExpect(jsonPath("$.total").value(0));assertFalse(farmer.get("password").equals("Demo123456"));
 }
 @Test void rejectResubmitWithdrawAndExpire()throws Exception{
  Map<String,Object> p=product();long pid=create(p);review(pid,"REJECTED");mvc.perform(get("/api/products/"+pid).session(fs)).andExpect(jsonPath("$.reviews[0].result").value("REJECTED"));
  mvc.perform(put("/api/products/"+pid).session(fs).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isOk());mvc.perform(get("/api/products/"+pid).session(fs)).andExpect(jsonPath("$.status").value("PENDING"));
  mvc.perform(post("/api/products/"+pid+"/status").session(fs).contentType("application/json").content("{\"status\":\"WITHDRAWN\"}")).andExpect(status().isOk());
  Map<String,Object> expired=product();expired.put("owner_id",id(farmer,"id"));expired.put("supply_date",LocalDate.now().minusDays(1).toString());expired.put("image","/demo/fruit.svg");products.insert(expired);products.updateStatus(params("id",expired.get("id"),"status","APPROVED"));mvc.perform(get("/api/products").param("name",expired.get("name").toString())).andExpect(jsonPath("$.total").value(0));
 }
 @Test void cancellationRejectionPaginationAndRequiredFields()throws Exception{
  Map<String,Object> missing=product();missing.remove("image");mvc.perform(post("/api/products").session(fs).contentType("application/json").content(json.writeValueAsString(missing))).andExpect(status().isBadRequest());missing=product();missing.put("supply_start",LocalDate.now().plusDays(20).toString());mvc.perform(post("/api/products").session(fs).contentType("application/json").content(json.writeValueAsString(missing))).andExpect(status().isBadRequest());
  String group="分页测试"+UUID.randomUUID().toString().substring(0,7);long pid=0;for(int i=0;i<11;i++){Map<String,Object> p=product();p.put("name",group+i);pid=create(p);}
  mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group).param("page","1")).andExpect(jsonPath("$.total").value(11)).andExpect(jsonPath("$.items.length()").value(9));mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group).param("page","2")).andExpect(jsonPath("$.items.length()").value(2));
  review(pid,"APPROVED");String input=json.writeValueAsString(params("quantity",10,"note","取消与拒绝流程测试","phone","13800138000","recipient_name","张三","shipping_address","湖南省长沙市岳麓区测试路1号"));
  long aid=((Number)json.readValue(mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(input)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();transition(aid,bs,"CANCELLED",200);transition(aid,fs,"ACCEPTED",400);
  long second=((Number)json.readValue(mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(input)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();transition(second,fs,"REJECTED",200);transition(second,bs,"COMPLETED",400);
  mvc.perform(put("/api/admin/users/"+other.get("id")).session(as).contentType("application/json").content("{\"name\":\"管理员修改资料\",\"phone\":\"13900139001\"}")).andExpect(status().isOk());assertEquals("管理员修改资料",users.findById(params("id",other.get("id"))).get("name"));mvc.perform(get("/api/admin/stats").session(as)).andExpect(status().isOk()).andExpect(jsonPath("$.byCategory.length()").value(5));
 }
 @Test void userNoticeAndImage()throws Exception{
  String username="r"+UUID.randomUUID().toString().substring(0,8);Map<String,Object> input=params("username",username,"password","Demo123456","name","注册用户","phone","13900139000","role","ADMIN");mvc.perform(post("/api/auth/register").contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());input.put("role","BUYER");mvc.perform(post("/api/auth/register").contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk());mvc.perform(post("/api/auth/register").contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  mvc.perform(put("/api/profile").session(bs).contentType("application/json").content("{\"name\":\"更新资料\",\"phone\":\"13900139000\"}")).andExpect(jsonPath("$.name").value("更新资料"));
  mvc.perform(put("/api/admin/users/"+buyer.get("id")).session(as).contentType("application/json").content("{\"enabled\":0}")).andExpect(status().isOk());mvc.perform(get("/api/applications").session(bs)).andExpect(status().isUnauthorized());
  Map<String,Object> notice=params("title","测试草稿","content","活动说明","status","DRAFT");long nid=((Number)json.readValue(mvc.perform(post("/api/notices").session(as).contentType("application/json").content(json.writeValueAsString(notice))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();notice.put("status","PUBLISHED");mvc.perform(put("/api/notices/"+nid).session(as).contentType("application/json").content(json.writeValueAsString(notice))).andExpect(status().isOk());mvc.perform(delete("/api/notices/"+nid).session(as)).andExpect(status().isOk());
  byte[] png=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=");org.springframework.mock.web.MockMultipartFile file=new org.springframework.mock.web.MockMultipartFile("file","test.png","image/png",png);
  String url=json.readValue(mvc.perform(multipart("/api/uploads").file(file).session(fs)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("url").toString();mvc.perform(get(url)).andExpect(status().isOk());java.nio.file.Files.deleteIfExists(java.nio.file.Path.of(url.substring(1)));
  mvc.perform(multipart("/api/uploads").file(new org.springframework.mock.web.MockMultipartFile("file","fake.png","image/png","bad".getBytes())).session(fs)).andExpect(status().isBadRequest());
 }

 @Test void marketplaceRecommendationsPrivateMessagesAndModeratedDemand() throws Exception {
  String tag = "蜜橘";
  mvc.perform(put("/api/profile").session(fs).contentType("application/json")
    .content(json.writeValueAsString(params("name", "农户", "phone", "13800138000", "tags", tag, "city_code", "430100"))))
    .andExpect(jsonPath("$.city_code").value("430100"));
  mvc.perform(put("/api/profile").session(bs).contentType("application/json")
    .content(json.writeValueAsString(params("name", "买家", "phone", "13800138000", "tags", tag))))
    .andExpect(jsonPath("$.tags").value(tag));
  Map<String, Object> listing = product();
  listing.put("name", tag);
  long productId = create(listing);
  mvc.perform(get("/api/inbox").session(as)).andExpect(jsonPath("$.items[0].target_id").value(productId));
  review(productId, "APPROVED");
  review(create(product()), "APPROVED");
  mvc.perform(get("/api/products").session(bs))
    .andExpect(jsonPath("$.items[0].id").value(productId))
    .andExpect(jsonPath("$.items[0].recommendation_reason").value("符合采购标签"));
  mvc.perform(get("/api/inbox").session(bs)).andExpect(jsonPath("$.items[0].target_id").value(productId));
  mvc.perform(get("/api/market/average").param("name", tag).param("unit", "斤"))
    .andExpect(jsonPath("$.samples").value(1)).andExpect(jsonPath("$.average").value(2.5));
  mvc.perform(get("/api/market/distribution")).andExpect(jsonPath("$[?(@.city_code == '430100')]").isNotEmpty());

  long buyerId = id(buyer, "id");
  long farmerId = id(farmer, "id");
  String attachment = json.writeValueAsString(params("body", "看看这批货", "product_id", productId));
  mvc.perform(post("/api/chats/" + buyerId).session(fs).contentType("application/json").content(attachment))
    .andExpect(status().isOk());
  mvc.perform(get("/api/chats/" + farmerId).session(bs))
    .andExpect(jsonPath("$[0].product_id").value(productId));
  mvc.perform(get("/api/chats/" + buyerId).session(os)).andExpect(jsonPath("$.length()").value(0));
  mvc.perform(post("/api/chats/" + buyerId).session(os).contentType("application/json").content(attachment))
    .andExpect(status().isForbidden());
  mvc.perform(post("/api/farmers/posts").session(fs).contentType("application/json")
    .content(json.writeValueAsString(params("body", "今天开始采摘")))).andExpect(status().isOk());
  mvc.perform(get("/api/farmers/" + farmerId))
    .andExpect(jsonPath("$.posts[0].body").value("今天开始采摘")).andExpect(jsonPath("$.phone").doesNotExist());

  String demand = json.writeValueAsString(params("name", tag, "quantity", 20, "unit", "斤", "category_id", 1,
    "deadline", LocalDate.now().plusDays(2).toString(), "description", "采购当季水果", "delivery_region", "广东省广州市白云区"));
  String body = mvc.perform(post("/api/demands").session(bs).contentType("application/json").content(demand))
    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  long demandId = ((Number) json.readValue(body, Map.class).get("id")).longValue();
  mvc.perform(get("/api/demands/" + demandId)).andExpect(status().isForbidden());
  String decision = json.writeValueAsString(params("result", "APPROVED", "comment", "信息完整"));
  mvc.perform(post("/api/demands/" + demandId + "/review").session(bs).contentType("application/json").content(decision))
    .andExpect(status().isForbidden());
  mvc.perform(post("/api/demands/" + demandId + "/review").session(as).contentType("application/json").content(decision))
    .andExpect(status().isOk());
  mvc.perform(get("/api/demands/" + demandId)).andExpect(jsonPath("$.name").value(tag));
  mvc.perform(get("/api/inbox").session(bs)).andExpect(jsonPath("$.items[0].kind").value("DEMAND"));
 }

 long applyQuantity(long pid, MockHttpSession session, Object quantity, int expected) throws Exception {
  var response = mvc.perform(post("/api/products/"+pid+"/applications").session(session).contentType("application/json")
    .content(json.writeValueAsString(params("quantity",quantity,"note","库存测试","phone","13800138000","recipient_name","张三","shipping_address","湖南省长沙市岳麓区测试路1号")))).andExpect(status().is(expected)).andReturn().getResponse();
  return expected == 200 ? ((Number)json.readValue(response.getContentAsString(),Map.class).get("id")).longValue() : 0;
 }
 void sale(long pid, MockHttpSession session, Object quantity, int expected) throws Exception {
  mvc.perform(post("/api/products/"+pid+"/sales").session(session).contentType("application/json")
    .content(json.writeValueAsString(params("quantity",quantity)))).andExpect(status().is(expected));
 }
 void stock(long pid, String quantity, String state) {
  var p=products.findById(params("id",pid));
  assertEquals(0,new java.math.BigDecimal(quantity).compareTo(new java.math.BigDecimal(p.get("quantity").toString())));
  assertEquals(state,p.get("status"));
 }
 @Test void manualSalesValidateQuantityPermissionsAndSellOut() throws Exception {
  long pid=create(product());review(pid,"APPROVED");
  sale(pid,os,10,403);sale(pid,bs,10,403);
  sale(pid,fs,0,400);sale(pid,fs,-1,400);sale(pid,fs,100.01,400);sale(pid,fs,0.001,400);
  sale(pid,fs,12.25,200);stock(pid,"87.75","APPROVED");
  applyQuantity(pid,bs,87.76,400);applyQuantity(pid,bs,0,400);
  sale(pid,fs,87.75,200);stock(pid,"0","SOLD");sale(pid,fs,1,400);applyQuantity(pid,bs,1,400);
  mvc.perform(get("/api/products").param("name",products.findById(params("id",pid)).get("name").toString())).andExpect(jsonPath("$.total").value(0));
 }
 @Test void completedOrderDeductsExactlyOnceAndPreservesReservedStock() throws Exception {
  long pid=create(product());review(pid,"APPROVED");
  long aid=applyQuantity(pid,bs,60,200);transition(aid,fs,"WAITING_PAYMENT",200);
  mvc.perform(get("/api/products/"+pid).session(bs)).andExpect(jsonPath("$.available_quantity").value(40));
  sale(pid,fs,41,400);sale(pid,fs,40,200);stock(pid,"60","APPROVED");
  transition(aid,bs,"WAITING_SHIPMENT",200);transition(aid,fs,"WAITING_RECEIPT",200);
  transition(aid,bs,"COMPLETED",200);stock(pid,"0","SOLD");
  transition(aid,bs,"COMPLETED",400);stock(pid,"0","SOLD");
  mvc.perform(get("/api/products/"+pid)).andExpect(status().isBadRequest());
 }
 @Test void competingApplicationsCannotOverReserveAndCancellationReleasesStock() throws Exception {
  long pid=create(product());review(pid,"APPROVED");
  MockHttpSession secondBuyer=login(account("BUYER"));
  long first=applyQuantity(pid,bs,70,200),second=applyQuantity(pid,secondBuyer,70,200);
  transition(first,fs,"WAITING_PAYMENT",200);transition(second,fs,"WAITING_PAYMENT",400);
  stock(pid,"100","APPROVED");
  transition(first,bs,"CANCELLED",200);stock(pid,"100","APPROVED");
  transition(second,fs,"WAITING_PAYMENT",200);
  transition(second,secondBuyer,"WAITING_SHIPMENT",200);transition(second,fs,"WAITING_RECEIPT",200);
  transition(second,secondBuyer,"COMPLETED",200);stock(pid,"30","APPROVED");
 }

 void batchReview(List<Long> ids, String result, String comment, MockHttpSession session, int expected) throws Exception {
  mvc.perform(post("/api/products/batch-review").session(session).contentType("application/json")
    .content(json.writeValueAsString(params("ids",ids,"result",result,"comment",comment)))).andExpect(status().is(expected));
 }
 @Test void allReviewEndpointsAllowEmptyApprovalButRequireRejectionReason() throws Exception {
  for (String kind : List.of("product", "batch", "demand")) {
   long rejected = kind.equals("demand") ? createDemand(demandInput()) : create(product());
   String endpoint = kind.equals("demand") ? "/api/demands/"+rejected+"/review" : kind.equals("batch") ? "/api/products/batch-review" : "/api/products/"+rejected+"/review";
   for (int variant=0;variant<4;variant++) {
    var input=params("result","REJECTED");
    if(kind.equals("batch"))input.put("ids",List.of(rejected));
    if(variant>0)input.put("comment",variant==1?null:variant==2?"":"  ");
    mvc.perform(post(endpoint).session(as).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
   }
   var rejection=params("result","REJECTED","comment","  请补全资料  ");
   if(kind.equals("batch"))rejection.put("ids",List.of(rejected));
   mvc.perform(post(endpoint).session(as).contentType("application/json").content(json.writeValueAsString(rejection))).andExpect(status().isOk());
   if(kind.equals("demand"))assertEquals("请补全资料",db.queryForObject("SELECT review_comment FROM marketplace_demands WHERE id=?",String.class,rejected));
   else mvc.perform(get("/api/products/"+rejected).session(as)).andExpect(jsonPath("$.reviews[0].comment").value("请补全资料"));
   for(int variant=0;variant<4;variant++) {
    long approved=kind.equals("demand")?createDemand(demandInput()):create(product());
    String approvalEndpoint=kind.equals("demand")?"/api/demands/"+approved+"/review":kind.equals("batch")?"/api/products/batch-review":"/api/products/"+approved+"/review";
    var input=params("result","APPROVED");
    if(kind.equals("batch"))input.put("ids",List.of(approved));
    if(variant>0)input.put("comment",variant==1?null:variant==2?"":"  ");
    mvc.perform(post(approvalEndpoint).session(as).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk());
    if(kind.equals("demand"))assertEquals("",db.queryForObject("SELECT review_comment FROM marketplace_demands WHERE id=?",String.class,approved));
    else mvc.perform(get("/api/products/"+approved).session(as)).andExpect(jsonPath("$.reviews[0].comment").value(""));
   }
  }
 }
 @Test void allReviewEndpointsRejectOverlongCommentsWithoutChangingStatus() throws Exception {
  for(String kind:List.of("product","batch","demand")) {
   long id=kind.equals("demand")?createDemand(demandInput()):create(product());
   String endpoint=kind.equals("demand")?"/api/demands/"+id+"/review":kind.equals("batch")?"/api/products/batch-review":"/api/products/"+id+"/review";
   for(String result:List.of("APPROVED","REJECTED")) {
    var input=params("result",result,"comment","长".repeat(501));if(kind.equals("batch"))input.put("ids",List.of(id));
    mvc.perform(post(endpoint).session(as).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
   }
   assertEquals("PENDING",db.queryForObject("SELECT status FROM "+(kind.equals("demand")?"marketplace_demands":"products")+" WHERE id=?",String.class,id));
  }
 }
 @Test void batchApprovalAndRejectionKeepIndividualHistory() throws Exception {
  long first=create(product()),second=create(product());
  mvc.perform(post("/api/products/batch-review").session(as).contentType("application/json")
    .content(json.writeValueAsString(params("ids",List.of(second,first),"result","APPROVED","comment","本批信息完整"))))
    .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(2));
  for(long pid:List.of(first,second)) {
   stock(pid,"100","APPROVED");
   mvc.perform(get("/api/products/"+pid).session(as)).andExpect(jsonPath("$.reviews.length()").value(1))
    .andExpect(jsonPath("$.reviews[0].comment").value("本批信息完整"));
  }
  long third=create(product()),fourth=create(product());
  batchReview(List.of(third,fourth),"REJECTED","请补充产地证明",as,200);
  for(long pid:List.of(third,fourth)) {
   stock(pid,"100","REJECTED");
   mvc.perform(get("/api/products/"+pid).session(fs)).andExpect(jsonPath("$.reviews[0].result").value("REJECTED"));
  }
  mvc.perform(get("/api/inbox").session(fs)).andExpect(jsonPath("$.items[0].target_id").value(fourth));
 }
 @Test void batchReviewRejectsUnauthorizedMalformedAndStaleSelections() throws Exception {
  long first=create(product()),second=create(product());
  batchReview(List.of(first,second),"APPROVED","同意",fs,403);
  batchReview(List.of(first,second),"APPROVED","同意",bs,403);
  batchReview(List.of(),"APPROVED","同意",as,400);
  batchReview(List.of(first,first),"APPROVED","同意",as,400);
  batchReview(List.of(first),"REJECTED","  ",as,400);
  batchReview(List.of(first),"SOLD","同意",as,400);
  batchReview(List.of(-1L),"APPROVED","同意",as,400);
  batchReview(java.util.stream.LongStream.rangeClosed(1,101).boxed().toList(),"APPROVED","同意",as,400);
  review(second,"APPROVED");
  batchReview(List.of(first,second),"REJECTED","已过期的选择",as,400);
  stock(first,"100","PENDING");stock(second,"100","APPROVED");
  mvc.perform(get("/api/products/"+first).session(as)).andExpect(jsonPath("$.reviews.length()").value(0));
  batchReview(List.of(first,Long.MAX_VALUE),"APPROVED","包含不存在的商品",as,404);
  stock(first,"100","PENDING");
 }

 @Test void allInboxReadIsAuthenticatedScopedAndExcludesPrivateChat() throws Exception {
  mvc.perform(post("/api/inbox/read-all")).andExpect(status().isUnauthorized());
  for(int i=0;i<55;i++)db.update("INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message) VALUES (?,'PRODUCT',1,'未读通知')",farmer.get("id"));
  db.update("INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message,read_at) VALUES (?,'PRODUCT',1,'已读通知','2020-01-01 00:00:00')",farmer.get("id"));
  db.update("INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message) VALUES (?,'CHAT',1,'历史私聊通知')",farmer.get("id"));
  for(var actor:List.of(buyer,admin))db.update("INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message) VALUES (?,'APPLICATION',1,'他人的通知')",actor.get("id"));
  mvc.perform(get("/api/inbox").session(fs)).andExpect(jsonPath("$.items.length()").value(50)).andExpect(jsonPath("$.unread").value(55));
  mvc.perform(post("/api/inbox/read-all").session(fs)).andExpect(status().isOk());
  mvc.perform(post("/api/inbox/read-all").session(fs)).andExpect(status().isOk());
  mvc.perform(get("/api/inbox").session(fs)).andExpect(jsonPath("$.unread").value(0)).andExpect(jsonPath("$.items[0].read_at").isNotEmpty());
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM marketplace_inbox WHERE recipient_id=? AND kind<>'CHAT' AND read_at IS NULL",Integer.class,farmer.get("id")));
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM marketplace_inbox WHERE recipient_id=? AND kind='CHAT' AND read_at IS NULL",Integer.class,farmer.get("id")));
  assertEquals("2020-01-01 00:00:00",db.queryForObject("SELECT DATE_FORMAT(read_at,'%Y-%m-%d %H:%i:%s') FROM marketplace_inbox WHERE recipient_id=? AND message='已读通知'",String.class,farmer.get("id")));
  mvc.perform(get("/api/inbox").session(bs)).andExpect(jsonPath("$.unread").value(1));
  mvc.perform(get("/api/inbox").session(as)).andExpect(jsonPath("$.unread").value(1));
  mvc.perform(post("/api/inbox/read-all").session(bs)).andExpect(status().isOk());
  mvc.perform(post("/api/inbox/read-all").session(as)).andExpect(status().isOk());
  mvc.perform(get("/api/inbox").session(bs)).andExpect(jsonPath("$.unread").value(0));
  mvc.perform(get("/api/inbox").session(as)).andExpect(jsonPath("$.unread").value(0));
 }
 @Test void applicationsRequireAndPersistPrivateShippingDetails() throws Exception {
  long pid=create(product());review(pid,"APPROVED");
  var input=params("quantity",10,"note","收货信息测试","phone","13800138000","recipient_name"," 张三 ","shipping_address"," 湖南省长沙市岳麓区测试路1号 ");
  for(String field:List.of("recipient_name","shipping_address")){
   var missing=new LinkedHashMap<>(input);missing.remove(field);
   mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(json.writeValueAsString(missing))).andExpect(status().isBadRequest());
   for(String invalid:List.of("  ","字".repeat(field.equals("recipient_name")?61:301))){
    missing.put(field,invalid);
    mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(json.writeValueAsString(missing))).andExpect(status().isBadRequest());
   }
  }
  long aid=((Number)json.readValue(mvc.perform(post("/api/products/"+pid+"/applications").session(bs).contentType("application/json").content(json.writeValueAsString(input)))
    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();
  db.update("UPDATE users SET name='修改后的采购方' WHERE id=?",buyer.get("id"));
  for(var session:List.of(bs,fs,as)){
   mvc.perform(get("/api/applications/"+aid+"/progress").session(session)).andExpect(status().isOk())
    .andExpect(jsonPath("$.order.recipient_name").value("张三")).andExpect(jsonPath("$.order.shipping_address").value("湖南省长沙市岳麓区测试路1号"));
  }
  mvc.perform(get("/api/applications/"+aid+"/progress").session(os)).andExpect(status().isForbidden());
  mvc.perform(get("/api/applications").session(bs)).andExpect(jsonPath("$[0].shipping_address").value("湖南省长沙市岳麓区测试路1号"));
  mvc.perform(get("/api/products/"+pid)).andExpect(jsonPath("$.shipping_address").doesNotExist());
  db.update("UPDATE applications SET recipient_name='',shipping_address='' WHERE id=?",aid);sqlSession.clearCache();
  mvc.perform(get("/api/applications/"+aid+"/progress").session(fs)).andExpect(status().isOk()).andExpect(jsonPath("$.order.shipping_address").value(""));
 }
 @Test void orderRejectionRequiresReasonAndIsVisibleToBothParties() throws Exception {
  long pid=create(product());review(pid,"APPROVED");long aid=applyQuantity(pid,bs,10,200);
  var input=params("status","REJECTED");
  mvc.perform(post("/api/applications/"+aid+"/status").session(fs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  for(String invalid:List.of("  ","字".repeat(501))){
   input.put("rejection_reason",invalid);
   mvc.perform(post("/api/applications/"+aid+"/status").session(fs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  }
  input.put("rejection_reason","  暂时无法安排运输  ");
  mvc.perform(post("/api/applications/"+aid+"/status").session(os).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isForbidden());
  mvc.perform(get("/api/applications/"+aid+"/progress").session(bs)).andExpect(jsonPath("$.order.status").value("PENDING"));
  mvc.perform(post("/api/applications/"+aid+"/status").session(fs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk());
  for(var session:List.of(bs,fs))mvc.perform(get("/api/applications/"+aid+"/progress").session(session))
   .andExpect(jsonPath("$.order.status").value("REJECTED")).andExpect(jsonPath("$.order.rejection_reason").value("暂时无法安排运输"));
  mvc.perform(get("/api/applications").session(bs)).andExpect(jsonPath("$[0].rejection_reason").value("暂时无法安排运输"));
  mvc.perform(post("/api/applications/"+aid+"/status").session(fs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  stock(pid,"100","APPROVED");
 }
 @Test void farmerTagsAreCataloguedAndVisibleOnPublicProfile() throws Exception {
  mvc.perform(get("/api/farmer-tags")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(5));
  var input=params("name","农户","phone","13800138000","tags","土豆,西红柿,土豆","city_code","110100");
  mvc.perform(put("/api/profile").session(fs).contentType("application/json").content(json.writeValueAsString(input)))
    .andExpect(status().isOk()).andExpect(jsonPath("$.tags").value("土豆,西红柿"));
  mvc.perform(get("/api/farmers/"+farmer.get("id"))).andExpect(jsonPath("$.tags").value("土豆,西红柿"));
  for(String invalid:List.of("自定义作物","食堂","苹果,鲜橙,蜜橘,柚子,梨,桃,葡萄,草莓,西瓜,香蕉,猕猴桃,柠檬,芒果")){
   input.put("tags",invalid);
   mvc.perform(put("/api/profile").session(fs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  }
  input.put("username","tag"+UUID.randomUUID().toString().substring(0,8));input.put("password","Demo123456");input.put("role","FARMER");input.put("tags","非法标签");
  mvc.perform(post("/api/auth/register").contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  assertNull(users.findByUsername(params("username",input.get("username"))));
 }
 @Test void farmerProfileOnlyShowsOwnApprovedCurrentPositiveStock() throws Exception {
  long current=create(product());review(current,"APPROVED");
  long pending=create(product());
  long expired=create(product());review(expired,"APPROVED");db.update("UPDATE products SET supply_date=? WHERE id=?",LocalDate.now().minusDays(1),expired);
  var futureInput=product();futureInput.put("supply_start",LocalDate.now().plusDays(2).toString());long future=create(futureInput);review(future,"APPROVED");
  long empty=create(product());review(empty,"APPROVED");db.update("UPDATE products SET quantity=0 WHERE id=?",empty);
  long withdrawn=create(product());review(withdrawn,"APPROVED");products.updateStatus(params("id",withdrawn,"status","WITHDRAWN"));
  mvc.perform(get("/api/farmers/"+farmer.get("id"))).andExpect(status().isOk())
    .andExpect(jsonPath("$.products.length()").value(1)).andExpect(jsonPath("$.products[0].id").value(current))
    .andExpect(jsonPath("$.products[0].price").value(2.5));
  mvc.perform(get("/api/farmers/"+other.get("id"))).andExpect(jsonPath("$.products.length()").value(0));
 }
 @Test void buyerTagsAreSharedValidatedAndBounded() throws Exception {
  mvc.perform(get("/api/buyer-tags")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4));
  var input=params("name","采购者","phone","13800138000","tags","食堂,水果,苹果,食堂");
  mvc.perform(put("/api/profile").session(bs).contentType("application/json").content(json.writeValueAsString(input)))
    .andExpect(status().isOk()).andExpect(jsonPath("$.tags").value("食堂,水果,苹果"));
  input.put("tags","随意自定义采购标签");
  mvc.perform(put("/api/profile").session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  input.put("tags","餐饮,食堂,酒店,生鲜超市,社区团购,水果批发,蔬菜批发,干货批发,粮食加工,烘焙,鲜榨,果汁,健康食品");
  mvc.perform(put("/api/profile").session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  input.put("username","tag"+UUID.randomUUID().toString().substring(0,8));input.put("password","Demo123456");input.put("role","BUYER");
  input.put("tags","非法标签");
  mvc.perform(post("/api/auth/register").contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  assertNull(users.findByUsername(params("username",input.get("username"))));
 }
 @Test void databaseFavoritesArePrivateIdempotentAndRemoveUnavailableItems() throws Exception {
  long pid=create(product());review(pid,"APPROVED");
  mvc.perform(put("/api/favorites/"+pid)).andExpect(status().isUnauthorized());
  mvc.perform(put("/api/favorites/"+pid).session(fs)).andExpect(status().isForbidden());
  mvc.perform(put("/api/favorites/"+pid).session(bs)).andExpect(status().isOk());
  mvc.perform(put("/api/favorites/"+pid).session(bs)).andExpect(status().isOk());
  mvc.perform(get("/api/favorites").session(bs)).andExpect(jsonPath("$.ids.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(pid));
  mvc.perform(get("/api/favorites").session(login(account("BUYER")))).andExpect(jsonPath("$.ids.length()").value(0));
  products.updateStatus(params("id",pid,"status","WITHDRAWN"));
  mvc.perform(get("/api/favorites").session(bs)).andExpect(jsonPath("$.items.length()").value(0));
  mvc.perform(delete("/api/favorites/"+pid).session(bs)).andExpect(status().isOk());
  mvc.perform(delete("/api/favorites/"+pid).session(bs)).andExpect(status().isOk());
  mvc.perform(get("/api/favorites").session(bs)).andExpect(jsonPath("$.ids.length()").value(0));
 }
 @Test void collaborativeFilteringUsesPurchasesAndFavoritesBeforePagination() throws Exception {
  String group="协同"+UUID.randomUUID().toString().substring(0,8);
  var p=product();p.put("name",group+"候选");long candidate=create(p);review(candidate,"APPROVED");
  p=product();p.put("name",group+"共同采购");long shared=create(p);review(shared,"APPROVED");
  var peer=account("BUYER");var ps=login(peer);
  long order=applyQuantity(shared,ps,1,200);transition(order,fs,"WAITING_PAYMENT",200);transition(order,ps,"WAITING_SHIPMENT",200);transition(order,fs,"WAITING_RECEIPT",200);transition(order,ps,"COMPLETED",200);
  mvc.perform(put("/api/favorites/"+shared).session(bs)).andExpect(status().isOk());
  mvc.perform(put("/api/favorites/"+candidate).session(ps)).andExpect(status().isOk());
  for(int i=0;i<10;i++){p=product();p.put("name",group+i);review(create(p),"APPROVED");}
  var ranking=recommendations.rank(buyer,"recommended");
  assertTrue(ranking.get(candidate).collaborative()>0);assertEquals(0,ranking.get(shared).collaborative());
  mvc.perform(get("/api/products").session(bs).param("name",group)).andExpect(jsonPath("$.total").value(12))
    .andExpect(jsonPath("$.items[0].id").value(candidate)).andExpect(jsonPath("$.items[0].recommendation_reason").value("相似采购商也喜欢"));
  mvc.perform(get("/api/products").param("name",group).param("sort","popular")).andExpect(jsonPath("$.items[0].id").value(shared));
  // Cold start keeps popularity available without fabricating similar-user matches.
  var cold=recommendations.rank(account("BUYER"),"recommended");assertTrue(cold.values().stream().allMatch(r->r.collaborative()==0));
  products.updateStatus(params("id",candidate,"status","WITHDRAWN"));
  assertFalse(recommendations.rank(buyer,"recommended").containsKey(candidate));
 }
 @Test void mapFarmerDirectoryFiltersRegionsAndHidesPrivateFields() throws Exception {
  db.update("INSERT INTO marketplace_profiles(user_id,tags,city_code) VALUES (?,?,?)",id(farmer,"id"),"苹果","440100");
  db.update("INSERT INTO marketplace_profiles(user_id,tags,city_code) VALUES (?,?,?)",id(other,"id"),"土豆","440000");
  mvc.perform(get("/api/market/farmers").param("province","44").param("city","440100"))
   .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id == "+farmer.get("id")+")]").isNotEmpty())
   .andExpect(jsonPath("$.items[0].phone").doesNotExist()).andExpect(jsonPath("$.items[0].password").doesNotExist());
  mvc.perform(get("/api/market/farmers").param("province","44").param("city","440000"))
   .andExpect(jsonPath("$.items[?(@.id == "+other.get("id")+")]").isNotEmpty());
  db.update("UPDATE users SET enabled=0 WHERE id=?",id(other,"id"));
  mvc.perform(get("/api/market/farmers").param("province","44").param("city","440000"))
   .andExpect(jsonPath("$.items[?(@.id == "+other.get("id")+")]").isEmpty());
  mvc.perform(get("/api/market/farmers").param("province","44").param("city","110100")).andExpect(status().isBadRequest());
  mvc.perform(get("/api/market/farmers").param("province","44").param("page","0")).andExpect(status().isBadRequest());
 }
 @Test void independentMarketTagsCombineWithNameSearchAndPriceSort() throws Exception {
  String group="标签"+UUID.randomUUID();
  var current=product();current.put("name",group+"草莓苹果橙西瓜葡萄桃枇杷");current.put("price",2);long fresh=create(current);review(fresh,"APPROVED");
  var presale=product();presale.put("name",group+"苹果预售");presale.put("price",1);presale.put("supply_start",LocalDate.now().plusDays(2).toString());long future=create(presale);review(future,"APPROVED");
  var originOnly=product();originOnly.put("name","别的商品");originOnly.put("origin",group);long otherId=create(originOnly);review(otherId,"APPROVED");
  mvc.perform(get("/api/products").param("name",group)).andExpect(jsonPath("$.total").value(2));
  mvc.perform(get("/api/products").param("name",group).param("selection","presale").param("sort","price_asc"))
   .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(future));
  mvc.perform(get("/api/products").param("name",group).param("available","yes"))
   .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(fresh));
  mvc.perform(get("/api/products").param("name",group).param("selection","seasonal").param("sort","price_desc"))
   .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(fresh));
  mvc.perform(get("/api/products").param("name",group).param("selection","popular")).andExpect(jsonPath("$.total").value(0));
  mvc.perform(put("/api/favorites/"+fresh).session(bs)).andExpect(status().isOk());
  mvc.perform(get("/api/products").param("name",group).param("selection","popular").param("sort","price_desc"))
   .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(fresh));
 }
 @Test void seasonalAndPresaleRecommendationsRespectVisibilityAndColdStart() throws Exception {
  String group="时令"+UUID.randomUUID().toString().substring(0,8);
  var p=product();p.put("name",group+"苹果");p.put("supply_start",LocalDate.now().plusDays(2).toString());long future=create(p);review(future,"APPROVED");
  p=product();p.put("name",group+"草莓苹果橙西瓜葡萄桃枇杷");long fresh=create(p);review(fresh,"APPROVED");
  p=product();p.put("name",group+"未审核");long pending=create(p);
  mvc.perform(get("/api/products").param("name",group).param("sort","presale")).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(future));
  mvc.perform(get("/api/products").param("name",group).param("sort","seasonal")).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(fresh));
  mvc.perform(get("/api/products").param("name",group).param("sort","presale").param("available","yes")).andExpect(jsonPath("$.total").value(0));
  assertFalse(recommendations.rank(buyer,"recommended").containsKey(pending));
  assertTrue(cn.agri.service.RecommendationService.isSeasonal("西瓜",LocalDate.of(2026,7,1)));
  assertFalse(cn.agri.service.RecommendationService.isSeasonal("西瓜",LocalDate.of(2026,1,1)));
  assertEquals(0,cn.agri.service.RecommendationService.similarity(Map.of(1L,2.0),Map.of(2L,2.0)));
 }

 Map<String,Object> progress(long aid,MockHttpSession session) throws Exception {
  return json.readValue(mvc.perform(get("/api/applications/"+aid+"/progress").session(session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class);
 }
 @Test void orderProgressRecordsActorsTimesAndAvailableActionsThroughCompletion() throws Exception {
  long pid=create(product());review(pid,"APPROVED");long aid=applyQuantity(pid,bs,20,200);
  var initial=progress(aid,bs);
  assertEquals(false,initial.get("legacy_history"));
  assertEquals(1,((List<?>)initial.get("events")).size());
  mvc.perform(get("/api/applications/"+aid+"/progress").session(fs))
   .andExpect(jsonPath("$.order.product_name").isNotEmpty()).andExpect(jsonPath("$.actions[0].status").value("WAITING_PAYMENT"));
  transition(aid,fs,"WAITING_PAYMENT",200);
  mvc.perform(get("/api/applications/"+aid+"/progress").session(bs)).andExpect(jsonPath("$.actions[0].label").value("标记已付款"));
  transition(aid,bs,"WAITING_SHIPMENT",200);transition(aid,fs,"WAITING_RECEIPT",200);transition(aid,bs,"COMPLETED",200);
  var detail=progress(aid,bs);var events=(List<Map<String,Object>>)detail.get("events");
  assertEquals(List.of("PENDING","WAITING_PAYMENT","WAITING_SHIPMENT","WAITING_RECEIPT","COMPLETED"),events.stream().map(e->e.get("to_status")).toList());
  assertNull(events.get(0).get("from_status"));
  for(int i=0;i<events.size();i++) {
   var e=events.get(i);assertNotNull(e.get("created_at"));assertNotNull(e.get("actor_name"));
   assertEquals(i%2==0?id(buyer,"id"):id(farmer,"id"),((Number)e.get("actor_id")).longValue());
   if(i>0)assertEquals(events.get(i-1).get("to_status"),e.get("from_status"));
  }
  assertEquals(List.of(),detail.get("actions"));assertEquals(false,detail.get("legacy_history"));stock(pid,"80","APPROVED");
  transition(aid,bs,"COMPLETED",400);assertEquals(5,((List<?>)progress(aid,bs).get("events")).size());
 }
 @Test void orderProgressProtectsOtherUsersAndRecordsCancellationOrRejection() throws Exception {
  long pid=create(product());review(pid,"APPROVED");long aid=applyQuantity(pid,bs,20,200);
  mvc.perform(get("/api/applications/"+aid+"/progress")).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/applications/"+aid+"/progress").session(os)).andExpect(status().isForbidden());
  mvc.perform(get("/api/applications/"+aid+"/progress").session(login(account("BUYER")))).andExpect(status().isForbidden());
  mvc.perform(get("/api/applications/"+aid+"/progress").session(as)).andExpect(status().isOk()).andExpect(jsonPath("$.actions.length()").value(0));
  transition(aid,os,"WAITING_PAYMENT",403);transition(aid,bs,"COMPLETED",400);
  assertEquals(1,((List<?>)progress(aid,bs).get("events")).size());
  transition(aid,fs,"WAITING_PAYMENT",200);transition(aid,bs,"CANCELLED",200);
  mvc.perform(get("/api/applications/"+aid+"/progress").session(fs)).andExpect(jsonPath("$.events[2].to_status").value("CANCELLED"))
    .andExpect(jsonPath("$.events[2].actor_role").value("BUYER")).andExpect(jsonPath("$.actions.length()").value(0));
  assertEquals(0,new java.math.BigDecimal("100").compareTo(new java.math.BigDecimal(products.findById(params("id",pid)).get("quantity").toString())));
  long rejected=applyQuantity(pid,bs,10,200);transition(rejected,fs,"REJECTED",200);
  mvc.perform(get("/api/applications/"+rejected+"/progress").session(bs)).andExpect(jsonPath("$.events.length()").value(2)).andExpect(jsonPath("$.events[1].to_status").value("REJECTED"));
  mvc.perform(get("/api/applications/"+Long.MAX_VALUE+"/progress").session(bs)).andExpect(status().isNotFound());
 }
 @Test void historicalOrderProgressNeverFabricatesOldEvents() throws Exception {
  long pid=create(product());review(pid,"APPROVED");
  var old=params("product_id",pid,"buyer_id",id(buyer,"id"),"quantity",10,"note","历史申请","phone","13800138000","recipient_name","","shipping_address","");applications.insert(old);
  long aid=id(old,"id");applications.updateStatus(params("id",aid,"status","ACCEPTED"));
  mvc.perform(get("/api/applications/"+aid+"/progress").session(bs)).andExpect(jsonPath("$.legacy_history").value(true))
    .andExpect(jsonPath("$.events.length()").value(0)).andExpect(jsonPath("$.order.created_at").isNotEmpty())
    .andExpect(jsonPath("$.actions[0].status").value("WAITING_SHIPMENT"));
  transition(aid,bs,"WAITING_SHIPMENT",200);
  mvc.perform(get("/api/applications/"+aid+"/progress").session(fs)).andExpect(jsonPath("$.legacy_history").value(true))
    .andExpect(jsonPath("$.events.length()").value(1)).andExpect(jsonPath("$.events[0].from_status").value("ACCEPTED"))
    .andExpect(jsonPath("$.events[0].to_status").value("WAITING_SHIPMENT"));
 }

 Map<String,Object> demandInput() {return params("name","需求"+UUID.randomUUID().toString().substring(0,8),"category_id",1,"quantity",100,"unit","斤","deadline",LocalDate.now().plusDays(3).toString(),"description","要求规格一致，支持分批交货","delivery_region","广东省广州市白云区");}
 long createDemand(Map<String,Object> input) throws Exception {
  return ((Number)json.readValue(mvc.perform(post("/api/demands").session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();
 }
 void demandReview(long id,String result) throws Exception {
  mvc.perform(post("/api/demands/"+id+"/review").session(as).contentType("application/json").content(json.writeValueAsString(params("result",result,"comment","请确认采购规格")))).andExpect(status().isOk());
 }
 @Test void demandDeliveryRegionIsRequiredBoundedAndPublicOnlyAfterReview() throws Exception {
  var input=demandInput();input.remove("delivery_region");
  mvc.perform(post("/api/demands").session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  input.put("delivery_region"," ");mvc.perform(post("/api/demands").session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  input.put("delivery_region","地".repeat(121));mvc.perform(post("/api/demands").session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  input.put("delivery_region","广东省广州市白云区");
  mvc.perform(post("/api/demands").session(fs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isForbidden());
  long id=createDemand(input);mvc.perform(get("/api/demands/"+id)).andExpect(status().isForbidden());demandReview(id,"APPROVED");
  mvc.perform(get("/api/demands").param("keyword",input.get("name").toString())).andExpect(jsonPath("$[0].delivery_region").value(input.get("delivery_region")));
  mvc.perform(get("/api/demands/"+id)).andExpect(jsonPath("$.delivery_region").value(input.get("delivery_region"))).andExpect(jsonPath("$.review_comment").doesNotExist());
 }
 @Test void demandEditsRequireOwnerAndReturnApprovedOrRejectedDemandToReview() throws Exception {
  var input=demandInput();long id=createDemand(input);demandReview(id,"APPROVED");
  for(var session:List.of(fs,as,login(account("BUYER"))))mvc.perform(put("/api/demands/"+id).session(session).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isForbidden());
  input.put("delivery_region","湖南省长沙市岳麓区");input.put("quantity",200);
  mvc.perform(put("/api/demands/"+id).session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk());
  mvc.perform(get("/api/demands/"+id).session(bs)).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.updated_at").isNotEmpty())
    .andExpect(jsonPath("$.review_comment").value("")).andExpect(jsonPath("$.delivery_region").value("湖南省长沙市岳麓区"));
  mvc.perform(get("/api/demands").param("keyword",input.get("name").toString())).andExpect(jsonPath("$.length()").value(0));
  demandReview(id,"REJECTED");
  mvc.perform(put("/api/demands/"+id).session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk());
  mvc.perform(get("/api/demands/"+id).session(bs)).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.review_comment").value(""));
 }
 @Test void closingDemandHidesItAndPreservesExistingChatsAndOrders() throws Exception {
  var input=demandInput();long id=createDemand(input);demandReview(id,"APPROVED");
  long pid=create(product());review(pid,"APPROVED");long aid=applyQuantity(pid,bs,10,200);
  mvc.perform(post("/api/chats/"+farmer.get("id")).session(bs).contentType("application/json").content("{\"body\":\"沟通采购需求\"}")).andExpect(status().isOk());
  mvc.perform(post("/api/demands/"+id+"/close")).andExpect(status().isUnauthorized());
  for(var session:List.of(fs,as,login(account("BUYER"))))mvc.perform(post("/api/demands/"+id+"/close").session(session)).andExpect(status().isForbidden());
  mvc.perform(post("/api/demands/"+id+"/close").session(bs)).andExpect(status().isOk());
  mvc.perform(get("/api/demands/"+id).session(bs)).andExpect(jsonPath("$.status").value("CLOSED")).andExpect(jsonPath("$.closed_at").isNotEmpty());
  mvc.perform(get("/api/demands").param("keyword",input.get("name").toString())).andExpect(jsonPath("$.length()").value(0));
  mvc.perform(get("/api/demands/"+id)).andExpect(status().isForbidden());
  mvc.perform(put("/api/demands/"+id).session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isBadRequest());
  mvc.perform(post("/api/demands/"+id+"/review").session(as).contentType("application/json").content("{\"result\":\"APPROVED\",\"comment\":\"不能重新打开\"}")).andExpect(status().isBadRequest());
  mvc.perform(get("/api/chats/"+farmer.get("id")).session(bs)).andExpect(jsonPath("$[0].body").value("沟通采购需求"));
  assertEquals("PENDING",applications.findById(params("id",aid)).get("status"));
 }
 @Test void oldDemandWithMissingDeliveryRegionRemainsReadableAndCanBeCompletedOnEdit() throws Exception {
  var input=demandInput();
  db.update("INSERT INTO marketplace_demands(buyer_id,category_id,name,quantity,unit,deadline,description,status) VALUES (?,1,?,100,'斤',?,?,'APPROVED')",id(buyer,"id"),input.get("name"),input.get("deadline"),input.get("description"));
  long id=db.queryForObject("SELECT id FROM marketplace_demands WHERE buyer_id=? AND name=?",Long.class,id(buyer,"id"),input.get("name"));
  mvc.perform(get("/api/demands/"+id)).andExpect(status().isOk()).andExpect(jsonPath("$.delivery_region").value(""));
  mvc.perform(put("/api/demands/"+id).session(bs).contentType("application/json").content(json.writeValueAsString(input))).andExpect(status().isOk());
  mvc.perform(get("/api/demands/"+id).session(bs)).andExpect(jsonPath("$.delivery_region").value(input.get("delivery_region"))).andExpect(jsonPath("$.status").value("PENDING"));
 }
 @Test void publicationFiltersAndPrivateReviewFeedbackRespectOwnerAndDateBoundaries() throws Exception {
  String group="发布管理"+UUID.randomUUID().toString().substring(0,8);
  var p=product();p.put("name",group+"临期");p.put("supply_date",LocalDate.now().plusDays(3).toString());long near=create(p);review(near,"APPROVED");
  p=product();p.put("name",group+"今日截止");p.put("supply_date",LocalDate.now().toString());long today=create(p);review(today,"APPROVED");
  p=product();p.put("name",group+"远期");long distant=create(p);review(distant,"APPROVED");
  p=product();p.put("name",group+"驳回");long rejected=create(p);review(rejected,"REJECTED");
  p=product();p.put("name",group+"过期");long expired=create(p);review(expired,"APPROVED");db.update("UPDATE products SET supply_date=DATE_SUB(CURRENT_DATE,INTERVAL 1 DAY) WHERE id=?",expired);
  mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group).param("publication","expiring")).andExpect(jsonPath("$.total").value(2));
  mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group).param("publication","expired")).andExpect(jsonPath("$.items[0].id").value(expired));
  mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group).param("publication","rejected")).andExpect(jsonPath("$.items[0].latest_review_comment").value("测试审核意见"));
  mvc.perform(get("/api/products").param("name",group).param("publication","expiring")).andExpect(status().isBadRequest());
  mvc.perform(get("/api/products").param("name",group)).andExpect(jsonPath("$.items[0].latest_review_comment").isEmpty());
  long aid=applyQuantity(near,bs,10,200);
  mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group+"临期")).andExpect(jsonPath("$.items[0].active_applications").value(1));
  mvc.perform(get("/api/products/"+near).session(fs)).andExpect(jsonPath("$.active_applications").value(1));
  transition(aid,bs,"CANCELLED",200);
  mvc.perform(post("/api/products/"+near+"/status").session(fs).contentType("application/json").content("{\"status\":\"WITHDRAWN\"}")).andExpect(status().isOk());
  mvc.perform(get("/api/products").session(fs).param("scope","mine").param("name",group).param("publication","ended")).andExpect(jsonPath("$.items[0].id").value(near));
 }

 @Test void chatUnreadIsSeparateFromInboxAndReadCursorCannotClearOtherPeersOrNewerMessages() throws Exception {
  long farmerId=id(farmer,"id"), buyerId=id(buyer,"id");
  mvc.perform(post("/api/chats/"+farmerId).session(bs).contentType("application/json").content("{\"body\":\"第一条\"}")).andExpect(status().isOk());
  long first=db.queryForObject("SELECT MAX(id) FROM marketplace_messages WHERE sender_id=? AND recipient_id=?",Long.class,buyerId,farmerId);
  mvc.perform(get("/api/chats/unread").session(fs)).andExpect(jsonPath("$.total").value(1));
  mvc.perform(get("/api/inbox").session(fs)).andExpect(jsonPath("$.unread").value(0)).andExpect(jsonPath("$.items.length()").value(0));
  mvc.perform(post("/api/chats/"+farmerId+"/read").session(os).contentType("application/json").content(json.writeValueAsString(params("through",first)))).andExpect(status().isBadRequest());
  mvc.perform(post("/api/chats/"+farmerId).session(bs).contentType("application/json").content("{\"body\":\"第二条\"}")).andExpect(status().isOk());
  mvc.perform(post("/api/chats/"+buyerId+"/read").session(fs).contentType("application/json").content(json.writeValueAsString(params("through",first)))).andExpect(status().isOk());
  mvc.perform(get("/api/chats/unread").session(fs)).andExpect(jsonPath("$.total").value(1));
  long latest=db.queryForObject("SELECT MAX(id) FROM marketplace_messages WHERE sender_id=? AND recipient_id=?",Long.class,buyerId,farmerId);
  mvc.perform(post("/api/chats/"+buyerId+"/read").session(fs).contentType("application/json").content(json.writeValueAsString(params("through",latest)))).andExpect(status().isOk());
  mvc.perform(post("/api/chats/"+buyerId+"/read").session(fs).contentType("application/json").content(json.writeValueAsString(params("through",first)))).andExpect(status().isOk());
  mvc.perform(get("/api/chats/unread").session(fs)).andExpect(jsonPath("$.total").value(0));
  db.update("INSERT INTO marketplace_inbox(recipient_id,kind,target_id,message) VALUES (?,'CHAT',?,'历史私聊通知')",farmerId,buyerId);
  mvc.perform(get("/api/inbox").session(fs)).andExpect(jsonPath("$.unread").value(0)).andExpect(jsonPath("$.items.length()").value(0));
  mvc.perform(get("/api/chats/unread")).andExpect(status().isUnauthorized());
 }
}
