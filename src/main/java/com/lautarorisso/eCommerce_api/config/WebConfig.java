package com.lautarorisso.eCommerce_api.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

  @Override
  public void addViewControllers(ViewControllerRegistry registry) {
    registry.addViewController("/scalar").setViewName("forward:/scalar/index.html");
    registry.addViewController("/scalar/").setViewName("forward:/scalar/index.html");
  }
}
