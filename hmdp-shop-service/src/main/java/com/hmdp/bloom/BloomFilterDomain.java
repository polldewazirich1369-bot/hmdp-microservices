package com.hmdp.bloom;

import java.util.Arrays;

public enum BloomFilterDomain {
    SHOP("shop"),
    BLOG("blog"),
    VOUCHER("voucher");

    private final String configKey;

    BloomFilterDomain(String configKey) {
        this.configKey = configKey;
    }

    public String getConfigKey() {
        return configKey;
    }

    public static BloomFilterDomain fromConfigKey(String key) {
        return Arrays.stream(values())
                .filter(d -> d.configKey.equalsIgnoreCase(key))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown bloom domain: " + key));
    }
}
