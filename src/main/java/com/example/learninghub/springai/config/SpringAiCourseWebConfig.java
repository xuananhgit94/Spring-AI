package com.example.learninghub.springai.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Each course of the learning hub owns one package and one URL prefix.
 * Every controller under {@code com.example.learninghub.springai} is served below
 * {@code /api/spring-ai}, mirroring the {@code /spring-ai} route of the AI-UI front end,
 * so controllers only declare their own path (e.g. {@code @RequestMapping("/basic")}).
 */
@Configuration
public class SpringAiCourseWebConfig implements WebMvcConfigurer {

    public static final String API_PREFIX = "/api/spring-ai";
    private static final String COURSE_PACKAGE = "com.example.learninghub.springai";

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix(API_PREFIX, HandlerTypePredicate.forBasePackage(COURSE_PACKAGE));
    }
}
