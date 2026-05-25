package com.hmdp.config;

import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.Collections;

@Component
public class SeckillSentinelConfig {

    @PostConstruct
    public void initSeckillRules() {
        FlowRule rule = new FlowRule();
        rule.setResource("seckillVoucher");
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(200);
        FlowRuleManager.loadRules(Collections.singletonList(rule));
    }
}
