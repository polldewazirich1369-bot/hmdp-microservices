package com.hmdp.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordEncoderTest {

    @Test
    void encodeForSeedIsDeterministic() {
        String encoded = PasswordEncoder.encodeForSeed("123456");
        assertEquals(encoded, PasswordEncoder.encodeForSeed("123456"));
        assertTrue(PasswordEncoder.matches(encoded, "123456"));
    }
}
