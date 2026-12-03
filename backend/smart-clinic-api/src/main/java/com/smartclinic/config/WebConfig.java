package com.smartclinic.config;

import com.smartclinic.authorization.TenantContextInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    @org.springframework.beans.factory.annotation.Autowired
    private com.smartclinic.billing.SubscriptionGuard subscriptionGuard;
    private final TenantContextInterceptor tenantInterceptor;

    public WebConfig(TenantContextInterceptor tenantInterceptor) {
        this.tenantInterceptor = tenantInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(tenantInterceptor).addPathPatterns("/api/v1/**");
        // After the tenant interceptor, so the organization is known.
        registry.addInterceptor(subscriptionGuard).addPathPatterns("/api/v1/**");
    }
}
