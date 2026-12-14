package me.kitakeyos.j2me.infrastructure.persistence.network;

import me.kitakeyos.j2me.domain.network.model.RedirectionRule;
import me.kitakeyos.j2me.domain.network.repository.NetworkRuleCodec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persists {@link RedirectionRule} as {@code redirect.N.*} properties.
 */
public class RedirectionRuleCodec implements NetworkRuleCodec<RedirectionRule> {

    @Override
    public String typeId() {
        return "redirect";
    }

    @Override
    public Class<RedirectionRule> ruleType() {
        return RedirectionRule.class;
    }

    @Override
    public Map<String, String> encode(RedirectionRule rule) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("host", rule.getHostPattern());
        fields.put("port", String.valueOf(rule.getPort()));
        fields.put("targetHost", rule.getTargetHost());
        fields.put("targetPort", String.valueOf(rule.getTargetPort()));
        fields.put("app", rule.getScopeAppId());
        fields.put("profile", rule.getScopeProfileId());
        fields.put("enabled", String.valueOf(rule.isEnabled()));
        return fields;
    }

    @Override
    public RedirectionRule decode(Map<String, String> fields) {
        // originalHost/originalPort: files written before rules had host patterns
        String host = fields.containsKey("host") ? fields.get("host") : fields.get("originalHost");
        String port = fields.containsKey("port") ? fields.get("port") : fields.get("originalPort");
        String targetHost = fields.get("targetHost");
        if (host == null || targetHost == null) {
            return null;
        }
        RedirectionRule rule = new RedirectionRule(host,
                RuleFields.asInt(port, 0),
                targetHost,
                RuleFields.asInt(fields.get("targetPort"), 0));
        rule.setScope(fields.get("app"), fields.get("profile"));
        rule.setEnabled(RuleFields.asBoolean(fields.get("enabled"), true));
        return rule;
    }
}
