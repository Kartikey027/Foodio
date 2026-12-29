package food.ordering;
import static food.market.Store.*;
import food.market.Store;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/work")
@Transactional
class Workflow {
 final Store store;final JdbcTemplate db;final DemoGateway gateway;
 Workflow(Store store,DemoGateway gateway){this.store=store;db=store.db;this.gateway=gateway;}
 @GetMapping Object queue(){
 var rows=db.queryForList("select p.id,p.created,p.restaurant_name,p.status,p.destination,p.total,p.subtotal,p.discount,p.fee,m.status as payment from purchase p join payment m on p.id=m.order_id join restaurant r on r.id=p.restaurant_id where p.customer=? order by p.created desc",store.me());
 for(var row:rows){
 row.put("items",db.queryForList("select name,price,qty from order_line where order_id=?",row.get("id")));
 row.put("history",db.queryForList("select state,occurred,reason from history where order_id=? order by id",row.get("id")));
 }return rows;
 }
 @PostMapping("/{id}/demo/{result}") void simulate(@PathVariable UUID id,@PathVariable String result){
 var p=store.one("select m.* from payment m join purchase p on m.order_id=p.id where p.id=? and p.customer=? for update",id,store.me());
 gateway.simulate(new DemoGateway.Event(id,(UUID)p.get("reference_id"),(BigDecimal)p.get("amount"),"INR",result),this::callback);
 }
 void callback(DemoGateway.Event e,byte[] signature){
 gateway.verify(e,signature);
 var p=store.one("select m.*,p.total,p.status as stage from payment m join purchase p on m.order_id=p.id where p.id=? and m.reference_id=? for update",e.order(),e.reference());
 check(e.amount().compareTo((BigDecimal)p.get("total"))==0&&e.amount().compareTo((BigDecimal)p.get("amount"))==0&&e.currency().equals(p.get("currency")),"Payment mismatch");
 if(e.result().equals(p.get("status")))return;
 check("PENDING".equals(p.get("status"))&&"PAYMENT_PENDING".equals(p.get("stage")),"Payment finalized");
 db.update("update payment set status=? where order_id=?",e.result(),e.order());
 transition(e.order(),e.result().equals("SUCCEEDED")?"PLACED":"PAYMENT_FAILED",null);
 }
 void transition(UUID id,String next,String reason){
 db.update("update purchase set status=? where id=?",next,id);
 db.update("insert into history(order_id,state,reason) values(?,?,?)",id,next,reason);store.audit(id,next);
 }
}
