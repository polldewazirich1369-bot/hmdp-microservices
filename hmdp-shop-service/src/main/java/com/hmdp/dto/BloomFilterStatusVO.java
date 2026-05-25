package com.hmdp.dto;

import lombok.Data;

@Data
public class BloomFilterStatusVO {
    private String domain;
    private boolean enabled;
    private boolean initialized;
    private long estimatedSize;
    private long expectedInsertions;
    private double falsePositiveProbability;
}
