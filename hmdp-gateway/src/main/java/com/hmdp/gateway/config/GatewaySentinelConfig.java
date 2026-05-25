package com.hmdp.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.HashSet;
import java.util.Set;

@Component
public class GatewaySentinelConfig {

    @PostConstruct
    public void initGatewayRules() {
        Set<GatewayFlowRule> rules = new HashSet<>();
        rules.add(buildRule("user-service", 800));
        rules.add(buildRule("shop-service", 800));
        rules.add(buildRule("voucher-service", 500));
        rules.add(buildRule("social-service", 800));
        rules.add(buildRule("search-service", 300));
        GatewayRuleManager.loadRules(rules);
    }

    private GatewayFlowRule buildRule(String routeId, double qps) {
        GatewayFlowRule rule = new GatewayFlowRule(routeId);
        rule.setCount(qps);
        rule.setIntervalSec(1);
        return rule;
    }
}
