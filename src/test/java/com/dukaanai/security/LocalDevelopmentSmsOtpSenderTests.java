package com.dukaanai.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LocalDevelopmentSmsOtpSenderTests {

    @Test
    void exposesFixedCodeOnlyThroughLocalSender() {
        SmsOtpSender sender = new LocalDevelopmentSmsOtpSender("123456");

        assertTrue(sender.isConfigured());
        assertEquals("123456", sender.fixedDevelopmentCode().orElseThrow());
    }
}
