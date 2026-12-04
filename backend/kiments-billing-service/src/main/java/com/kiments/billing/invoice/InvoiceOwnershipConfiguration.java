package com.kiments.billing.invoice;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.*;
import java.util.UUID;

@Configuration
public class InvoiceOwnershipConfiguration implements WebMvcConfigurer {
    private final InvoiceOwnership ownership;
    public InvoiceOwnershipConfiguration(InvoiceOwnership ownership){this.ownership=ownership;}
    @Override public void addInterceptors(InterceptorRegistry registry){
        registry.addInterceptor(new HandlerInterceptor(){
            @Override public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler){
                String path=request.getRequestURI();
                var match=java.util.regex.Pattern.compile("/api/v1/invoices/([0-9a-fA-F-]{36})(?:/.*)?").matcher(path);
                if(match.matches())ownership.requireInvoice(UUID.fromString(match.group(1)));
                if((path.startsWith("/api/v1/summaries/")||path.startsWith("/api/v1/voids/"))&&!ownership.unrestricted())throw InvoiceOwnership.denied();
                return true;
            }
        }).addPathPatterns("/api/v1/invoices/**","/api/v1/summaries/**","/api/v1/voids/**");
    }
}
