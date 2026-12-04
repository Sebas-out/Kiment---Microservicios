package com.kiments.salescustomers.security;
import org.junit.jupiter.api.Test;import org.springframework.mock.web.*;import org.springframework.security.core.context.SecurityContextHolder;import jakarta.servlet.FilterChain;
import static org.junit.jupiter.api.Assertions.*;import static org.mockito.Mockito.*;
class BillingCallbackFilterTest {
 @Test void onlyExactInternalRouteReceivesCallbackAuthority() throws Exception {
  try{
   var filter=new BillingCallbackFilter("test-only-secret");var request=new MockHttpServletRequest("POST","/api/v1/internal/sales/11111111-1111-4111-8111-111111111111/fiscal-status");var response=new MockHttpServletResponse();var chain=mock(FilterChain.class);
   filter.doFilter(request,response,chain);assertEquals(401,response.getStatus());verifyNoInteractions(chain);
   request=new MockHttpServletRequest("POST","/api/v1/internal/sales/11111111-1111-4111-8111-111111111111/fiscal-status");request.addHeader("X-Service-Token","test-only-secret");response=new MockHttpServletResponse();filter.doFilter(request,response,chain);
   assertEquals("BILLING_SERVICE",((CurrentUser)SecurityContextHolder.getContext().getAuthentication().getPrincipal()).role());
   assertTrue(SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream().allMatch(a->a.getAuthority().equals("BILLING_CALLBACK")));
  }finally{SecurityContextHolder.clearContext();}
 }
}
