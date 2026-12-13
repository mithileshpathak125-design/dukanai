package com.dukaanai.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
public class SmsOtpConfiguration {

    @Bean
    @Profile("!local")
    @ConditionalOnMissingBean(SmsOtpSender.class)
    SmsOtpSender unconfiguredSmsOtpSender() {
        return new UnconfiguredSmsOtpSender();
    }
}
