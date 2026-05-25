package com.hmdp.bloom;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class BloomFilterManagerTest {

    @Autowired
    private BloomFilterManager bloomFilterManager;

    @Test
    void rebuildShopShouldRejectUnknownId() {
        bloomFilterManager.rebuild(BloomFilterDomain.SHOP);
        assertFalse(bloomFilterManager.mightContain(BloomFilterDomain.SHOP, 999999L));
        assertTrue(bloomFilterManager.mightContain(BloomFilterDomain.SHOP, 1L));
    }

    @Test
    void rebuildBlogShouldRejectUnknownId() {
        bloomFilterManager.rebuild(BloomFilterDomain.BLOG);
        assertFalse(bloomFilterManager.mightContain(BloomFilterDomain.BLOG, 999999L));
    }

    @Test
    void rebuildVoucherShouldRejectUnknownId() {
        bloomFilterManager.rebuild(BloomFilterDomain.VOUCHER);
        assertFalse(bloomFilterManager.mightContain(BloomFilterDomain.VOUCHER, 999999L));
        assertTrue(bloomFilterManager.mightContain(BloomFilterDomain.VOUCHER, 1L));
    }

    @Test
    void addShouldMakeIdContainable() {
        bloomFilterManager.rebuild(BloomFilterDomain.SHOP);
        long fakeId = 88888888L;
        assertFalse(bloomFilterManager.mightContain(BloomFilterDomain.SHOP, fakeId));
        bloomFilterManager.add(BloomFilterDomain.SHOP, fakeId);
        assertTrue(bloomFilterManager.mightContain(BloomFilterDomain.SHOP, fakeId));
    }
}
