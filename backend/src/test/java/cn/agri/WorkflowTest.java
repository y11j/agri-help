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
 @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired UserMapper users;@Autowired ProductMapper products;@Autowired ConnectionMapper applications;
 Map<String,Object> farmer,buyer,admin,other;MockHttpSession fs,bs,as,os;
 Map<String,Object> account(String role)throws Exception{Map<String,Object> m=params("username","t"+UUID.randomUUID().toString().replace("-","").substring(0,16),"password",Passwords.hash("Demo123456"),"name","测试"+role,"phone","13800138000","role",role);users.insert(m);return m;}
 MockHttpSession login(Map<String,Object> u)throws Exception{return (MockHttpSession)mvc.perform(post("/api/auth/login").contentType("application/json").content(json.writeValueAsString(params("username",u.get("username"),"password","Demo123456")))).andExpect(status().isOk()).andReturn().getRequest().getSession();}
 @BeforeEach void setup()throws Exception{farmer=account("FARMER");buyer=account("BUYER");admin=account("ADMIN");other=account("FARMER");fs=login(farmer);bs=login(buyer);as=login(admin);os=login(other);}
 Map<String,Object> product(){return params("name","测试农产品"+UUID.randomUUID().toString().substring(0,8),"category_id",1,"origin","湖南长沙","quantity",100,"price",2.5,"unit","斤","supply_start",LocalDate.now().toString(),"supply_date",LocalDate.now().plusDays(10).toString(),"image","/demo/fruit.svg","reason","集中上市，寻找渠道","phone","13800138000");}
 long create(Map<String,Object> p)throws Exception{return ((Number)json.readValue(mvc.perform(post("/api/products").session(fs).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),Map.class).get("id")).longValue();}
 void review(long pid,String result)throws Exception{mvc.perform(post("/api/products/"+pid+"/review").session(as).contentType("application/json").content(json.writeValueAsString(params("result",result,"comment","测试审核意见")))).andExpect(status().isOk());}
 void transition(long aid,MockHttpSession session,String status,int expected)throws Exception{mvc.perform(post("/api/applications/"+aid+"/status").session(session).contentType("application/json").content(json.writeValueAsString(params("status",status)))).andExpect(status().is(expected));}
 @Test void completeWorkflowAndPermissions()throws Exception{
  mvc.perform(get("/api/admin/stats")).andExpect(status().isUnauthorized());mvc.perform(get("/api/admin/stats").session(bs)).andExpect(status().isForbidden());
  Map<String,Object> p=product();p.put("quantity",-1);mvc.perform(post("/api/products").session(fs).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isBadRequest());p.put("quantity",100);long pid=create(p);
  mvc.perform(get("/api/products/"+pid)).andExpect(status().isBadRequest());
  mvc.perform(put("/api/products/"+pid).session(os).contentType("application/json").content(json.writeValueAsString(p))).andExpect(status().isForbidden());
  mvc.perform(post("/api/products/"+pid+"/review").session(bs).contentType("application/json").content("{\"result\":\"APPROVED\",\"comment\":\"越权审核\"}")).andExpect(status().isForbidden());review(pid,"APPROVED");
  mvc.perform(get("/api/products").param("name",p.get("name").toString()).param("origin","长沙").param("category_id","1").param("min_price","2").param("max_price","3").param("since",LocalDate.now().toString())).andExpect(jsonPath("$.total").value(1));
  mvc.perform(get("/api/products?page=abc")).andExpect(status().isBadRequest());
  String input=json.writeValueAsString(params("quantity",20,"note","食堂采购","phone","13800138000"));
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
  review(pid,"APPROVED");String input=json.writeValueAsString(params("quantity",10,"note","取消与拒绝流程测试","phone","13800138000"));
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
  String tag = "蜜橘" + UUID.randomUUID().toString().substring(0, 8);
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
    .andExpect(jsonPath("$.items[0].recommendation_score").value(5));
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
    "deadline", LocalDate.now().plusDays(2).toString(), "description", "采购当季水果"));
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
    .content(json.writeValueAsString(params("quantity",quantity,"note","库存测试","phone","13800138000")))).andExpect(status().is(expected)).andReturn().getResponse();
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
  batchReview(List.of(first),"APPROVED","  ",as,400);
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
}
