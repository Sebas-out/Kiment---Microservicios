package com.kiments.salescustomers.security;
import jakarta.servlet.*;import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.*;import java.io.IOException;import java.nio.charset.StandardCharsets;import java.security.MessageDigest;
@Component
public class BillingCallbackFilter extends OncePerRequestFilter {
 private final String token;
 public BillingCallbackFilter(@Value("${INTERNAL_SERVICE_TOKEN:}") String token){this.token=token;}
 protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
  if(request.getRequestURI().matches("/api/v1/internal/sales/[0-9a-fA-F-]{36}/fiscal-status")&&request.getMethod().equals("POST")){
   String supplied=request.getHeader("X-Service-Token");
   if(token.isBlank()||supplied==null||!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),supplied.getBytes(StandardCharsets.UTF_8))){response.sendError(401);return;}
   var user=new CurrentUser(new UUID(0,4),"BILLING_SERVICE",Set.of("BILLING_CALLBACK"),null,null);
   SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null,List.of(new SimpleGrantedAuthority("BILLING_CALLBACK"))));
  }
  chain.doFilter(request,response);
 }
}
