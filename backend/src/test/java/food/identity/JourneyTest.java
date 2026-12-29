package food.identity;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE","spring.datasource.password=test"})
@AutoConfigureMockMvc
class JourneyTest {
 @Autowired MockMvc api;
 @Autowired ObjectMapper json;
 @Autowired JdbcTemplate db;
 JsonNode call(String token,String method,String path,Object body,int status)throws Exception{
 var req=request(HttpMethod.valueOf(method),"/api/v1/"+path).contentType("application/json").header("Idempotency-Key","test-order");
 if(token!=null)req.header("Authorization","Bearer "+token);
 if(body!=null)req.content(json.writeValueAsBytes(body));
 var res=api.perform(req).andReturn().getResponse();
 assertEquals(status,res.getStatus(),path+" "+res.getContentAsString());return json.readTree(res.getContentAsByteArray());
 }
 String actor(String role)throws Exception{
 String email=UUID.randomUUID()+"@example.com";
 var data=Map.of("name","Demo","email",email,"password","testpassword");
 call(null,"POST","auth/register",data,201);
 db.update("update account set role=? where email=?",role,email);
 return call(null,"POST","auth/login",data,200).get("token").asText();
 }
 @Test void journey()throws Exception{
 String owner=actor("RESTAURANT_OWNER"),admin=actor("ADMIN"),other=actor("RESTAURANT_OWNER");
 var profile=Map.of("name","Oven","cuisine","Italian","city","Delhi","street","Market","opens","00:00","closes","00:00","accepting",true);
 String id=call(owner,"POST","owner/restaurants",profile,200).get("id").asText();
 String root="owner/restaurants/"+id;
 call(other,"PUT",root,profile,404);
 call(owner,"POST",root+"/submit",null,200);
 call(null,"GET","restaurants/"+id,null,404);
 call(admin,"POST","admin/restaurants/"+id+"/ACTIVE",null,200);
 call(owner,"POST",root+"/categories",Map.of("name","Lunch"),200);
 String cat=call(owner,"GET",root+"/menu",null,200).get("categories").get(0).get("id").asText();
 var dish=new HashMap<String,Object>(Map.of("category",cat,"name","Pizza","price",300,"available",true,"veg",true));
 call(owner,"POST",root+"/dishes",dish,200);
 assertTrue(call(null,"GET","restaurants?q=pizza&veg=true&open=true",null,200).size()>0);
 String item=call(null,"GET","restaurants/"+id,null,200).get("items").get(0).get("id").asText();
 dish.put("price",350);
 call(owner,"PUT",root+"/dishes/"+item,dish,200);
 assertEquals(350,call(null,"GET","restaurants/"+id,null,200).get("items").get(0).get("price").asInt());
 }
}
