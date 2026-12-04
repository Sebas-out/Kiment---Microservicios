package com.kiments.salescustomers.reports;
import com.kiments.salescustomers.reports.service.DashboardService;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.exception.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.time.*;import java.sql.Timestamp;import java.util.*;
import static org.junit.jupiter.api.Assertions.*;import static org.mockito.Mockito.*;
class DashboardServiceTest {
 JdbcTemplate jdbc;DashboardService service;BranchSecurityService security;UUID branch=UUID.randomUUID();
 LocalDate day=LocalDate.now(ZoneId.of("America/Lima"));
 @BeforeEach void setup(){var ds=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=PostgreSQL;DB_CLOSE_DELAY=-1","sa","");jdbc=new JdbcTemplate(ds);
  jdbc.execute("CREATE SCHEMA sales");jdbc.execute("CREATE TABLE sales.sales(id UUID,branch_id UUID,created_at TIMESTAMP WITH TIME ZONE,commercial_status VARCHAR,document_type VARCHAR,total DECIMAL(12,2))");
  jdbc.execute("CREATE TABLE sales.sale_items(sale_id UUID,variant_id UUID,product_name_snapshot VARCHAR,color_name_snapshot VARCHAR,size_name_snapshot VARCHAR,quantity INT,total DECIMAL(12,2))");
  jdbc.execute("CREATE TABLE sales.sale_payments(sale_id UUID,payment_method_name_snapshot VARCHAR,amount_applied DECIMAL(12,2),operation_date DATE,created_at TIMESTAMP WITH TIME ZONE)");
  security=mock(BranchSecurityService.class);when(security.resolveBranchScope(null)).thenReturn(branch);service=new DashboardService(new NamedParameterJdbcTemplate(ds),security);
 }
 UUID sale(UUID scope,LocalDate date,int hour,String status,int total){var id=UUID.randomUUID();jdbc.update("INSERT INTO sales.sales(id,branch_id,created_at,commercial_status,document_type,total) VALUES(?,?,?,?,?,?)",id,scope,Timestamp.from(date.atTime(hour,0).atZone(ZoneId.of("America/Lima")).toInstant()),status,"NOTA_DE_VENTA",total);return id;}
 @Test void aggregatesAuthorizedSalesWithoutDuplicatesAndUsesPaymentOperationDate(){
  UUID id=sale(branch,day,10,"CONFIRMED",100);sale(branch,day,11,"CANCELLED",40);sale(branch,day,12,"DRAFT",900);sale(UUID.randomUUID(),day,10,"CONFIRMED",800);
  sale(branch,day.plusDays(1),0,"CONFIRMED",700);sale(branch,day.withDayOfMonth(1).minusDays(1),13,"CONFIRMED",200);
  UUID variant=UUID.randomUUID();for(int n=0;n<2;n++)jdbc.update("INSERT INTO sales.sale_items VALUES(?,?,?,?,?,?,?)",id,variant,"Polo","Azul","M",1,50);
  jdbc.update("INSERT INTO sales.sale_payments VALUES(?,?,?,?,?)",id,"Yape",60,java.sql.Date.valueOf(day),Timestamp.from(Instant.now()));
  jdbc.update("INSERT INTO sales.sale_payments VALUES(?,?,?,?,?)",id,"Efectivo",40,java.sql.Date.valueOf(day.minusDays(1)),Timestamp.from(Instant.now()));
  var result=service.load(null,day,day);assertEquals(100,result.totals().sales().intValue());assertEquals(1,result.totals().count());assertEquals(1,result.totals().cancelledCount());assertEquals(40,result.totals().cancelledAmount().intValue());assertEquals(2,result.totals().products());assertEquals(1,result.totals().variants());assertEquals(200,result.totals().previousMonth().intValue());assertEquals(24,result.sales().size());assertEquals(100,result.sales().get(10).amount().intValue());assertEquals(1,result.payments().size());assertEquals(60,result.payments().getFirst().value().intValue());assertEquals(2,result.products().getFirst().quantity());
 }
 @Test void validatesRangeAndPreservesAuthorization(){assertThrows(ApiException.class,()->service.load(null,day,day.minusDays(1)));assertThrows(ApiException.class,()->service.load(null,day.minusDays(366),day));assertThrows(ApiException.class,()->service.load(null,day,day.plusDays(1)));var other=UUID.randomUUID();when(security.resolveBranchScope(other)).thenThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","Forbidden"));assertThrows(ApiException.class,()->service.load(other,day,day));}
 @Test void zeroFillsDailyTrend(){var result=service.load(null,day.minusDays(6),day);assertEquals(7,result.sales().size());assertTrue(result.sales().stream().allMatch(p->p.amount().signum()==0));assertEquals(0,result.totals().count());}

 @Test void dashboardExcludesOtherSellersEvenInTheSameBranch(){
  jdbc.execute("ALTER TABLE sales.sales ADD seller_id UUID");
  UUID seller=UUID.randomUUID();when(security.resolveSellerScope(null)).thenReturn(seller);
  UUID mine=sale(branch,day,10,"CONFIRMED",25);sale(branch,day,10,"CONFIRMED",900);
  jdbc.update("UPDATE sales.sales SET seller_id=? WHERE id=?",seller,mine);
  var result=service.load(null,day,day);
  assertEquals(25,result.totals().sales().intValue());assertEquals(1,result.totals().count());
  assertEquals(25,result.totals().month().intValue());assertEquals(25,result.sales().get(10).amount().intValue());
 }
}
