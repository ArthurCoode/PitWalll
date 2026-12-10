package dev.arthur.pitwall.api;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class WebConfiguration implements WebMvcConfigurer {

	private final AdminProperties adminProperties;

	WebConfiguration(AdminProperties adminProperties) {
		this.adminProperties = adminProperties;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(new AdminTokenInterceptor(adminProperties)).addPathPatterns("/api/admin/**");
	}

}
