package com.kiments.salescustomers.reports;
import com.kiments.salescustomers.reports.service.UserReportService;
import com.kiments.salescustomers.security.*;
import com.kiments.salescustomers.exception.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.time.*;import java.sql.Timestamp;import java.util.*;
import static org.junit.jupiter.api.Assertions.*;import static org.mockito.Mockito.*;
class UserReportServiceTest {
 JdbcTemplate jdbc;UserReportService service;BranchSecurityService security;UUID branch=UUID.randomUUID();LocalDate today=LocalDate.now(ZoneId.of("America/Lima"));
 @BeforeEach void setup(){var ds=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=PostgreSQL;DB_CLOSE_DELAY=-1","sa","");jdbc=new JdbcTemplate(ds);jdbc.execute("CREATE SCHEMA sales");jdbc.execute("CREATE TABLE sales.sales(seller_id UUID,seller_name_snapshot VARCHAR,branch_id UUID,created_at TIMESTAMP WITH TIME ZONE,commercial_status VARCHAR,total DECIMAL(12,2))");security=mock(BranchSecurityService.class);when(security.resolveBranchScope(null)).thenReturn(branch);service=new UserReportService(new NamedParameterJdbcTemplate(ds),security);}
 void sale(UUID user,UUID scope,LocalDate day,String status,int amount){jdbc.update("INSERT INTO sales.sales VALUES(?,?,?,?,?,?)",user,"Mismo nombre",scope,Timestamp.from(day.atStartOfDay(ZoneId.of("America/Lima")).toInstant()),status,amount);}
 @Test void groupsBySellerIdAndSeparatesCancelledAndDraftSales(){var a=UUID.randomUUID();var b=UUID.randomUUID();sale(a,branch,today,"CONFIRMED",100);sale(a,branch,today,"CONFIRMED",150);sale(a,branch,today,"DRAFT",800);sale(a,UUID.randomUUID(),today,"CONFIRMED",900);sale(a,branch,today.plusDays(1),"CONFIRMED",1000);sale(b,branch,today,"CANCELLED",40);
  var result=service.load(null,today.minusDays(1),today);assertEquals(2,result.users().size());var first=result.users().stream().filter(u->u.sellerId().equals(a)).findFirst().orElseThrow();assertEquals(250,first.amount().intValue());assertEquals(2,first.sales());assertEquals(125,first.average().intValue());var other=result.users().stream().filter(u->u.sellerId().equals(b)).findFirst().orElseThrow();assertEquals(0,other.average().intValue());assertEquals(1,other.cancellations());assertEquals(40,other.cancelledAmount().intValue());assertEquals(2,result.daily().size());assertTrue(result.daily().stream().allMatch(day->day.date().equals(today)));}
 @Test void validatesRangesAndUnassignedScope(){assertThrows(ApiException.class,()->service.load(null,today,today.minusDays(1)));assertThrows(ApiException.class,()->service.load(null,today.minusDays(366),today));assertThrows(ApiException.class,()->service.load(null,today,today.plusDays(1)));reset(security);when(security.getCurrentUser()).thenReturn(new CurrentUser(UUID.randomUUID(),"VENTAS",Set.of("REPORT_READ"),null,null));assertThrows(ApiException.class,()->service.load(null,today,today));}
 @Test void preservesBranchDenialAndEmptyPeriods(){assertTrue(service.load(null,today,today).users().isEmpty());var other=UUID.randomUUID();when(security.resolveBranchScope(other)).thenThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","Forbidden"));assertThrows(ApiException.class,()->service.load(other,today,today));}
}
