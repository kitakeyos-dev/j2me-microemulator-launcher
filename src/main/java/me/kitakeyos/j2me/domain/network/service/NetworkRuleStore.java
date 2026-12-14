package me.kitakeyos.j2me.domain.network.service;

import me.kitakeyos.j2me.domain.network.model.RedirectionRule;
import me.kitakeyos.j2me.domain.network.model.SocketRule;
import me.kitakeyos.j2me.domain.network.repository.NetworkRuleRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

/**
 * Owns the configured connection rules and keeps them persisted.
 * List order is evaluation order: within a group the first match wins.
 */
public class NetworkRuleStore {

    private static final Logger logger = Logger.getLogger(NetworkRuleStore.class.getName());

    private final List<SocketRule> rules = new CopyOnWriteArrayList<>();
    private final NetworkRuleRepository repository;
    private final NetworkEvents events;

    public NetworkRuleStore(NetworkRuleRepository repository, NetworkEvents events) {
        this.repository = repository;
        this.events = events;
    }

    public void load() {
        List<SocketRule> loaded = repository.loadAll();
        rules.clear();
        rules.addAll(loaded);
        logger.info("Loaded " + loaded.size() + " network rules");
        events.fireRulesChanged();
    }

    public void addRule(SocketRule rule) {
        rules.add(rule);
        onModified();
    }

    public void removeRule(SocketRule rule) {
        rules.remove(rule);
        onModified();
    }

    /** Persist and announce an in-place edit of a rule already in the store. */
    public void ruleChanged() {
        onModified();
    }

    /**
     * Move a rule up (negative) or down (positive) among the rules of its type.
     */
    public synchronized void move(SocketRule rule, int delta) {
        List<SocketRule> copy = new ArrayList<>(rules);
        int from = copy.indexOf(rule);
        if (from < 0) {
            return;
        }
        int to = from;
        int step = delta < 0 ? -1 : 1;
        for (int moved = 0; moved < Math.abs(delta); ) {
            int next = to + step;
            if (next < 0 || next >= copy.size()) {
                break;
            }
            to = next;
            if (copy.get(to).getClass() == rule.getClass()) {
                moved++;
            }
        }
        if (to == from) {
            return;
        }
        copy.remove(from);
        copy.add(to, rule);
        rules.clear();
        rules.addAll(copy);
        onModified();
    }

    public List<SocketRule> getRules() {
        return Collections.unmodifiableList(rules);
    }

    public <T extends SocketRule> List<T> getRules(Class<T> type) {
        List<T> result = new ArrayList<>();
        for (SocketRule rule : rules) {
            if (type.isInstance(rule)) {
                result.add(type.cast(rule));
            }
        }
        return Collections.unmodifiableList(result);
    }

    public List<RedirectionRule> getRedirectionRules() {
        return getRules(RedirectionRule.class);
    }

    /** Drop every rule scoped to a game, e.g. when the game is uninstalled. */
    public void removeRulesForApp(String appId) {
        if (rules.removeIf(r -> r instanceof RedirectionRule && appId.equals(((RedirectionRule) r).getScopeAppId()))) {
            onModified();
        }
    }

    /** Drop every rule scoped to a profile, e.g. when the profile is deleted. */
    public void removeRulesForProfile(String profileId) {
        if (rules.removeIf(r -> r instanceof RedirectionRule
                && profileId.equals(((RedirectionRule) r).getScopeProfileId()))) {
            onModified();
        }
    }

    private void onModified() {
        repository.saveAll(new ArrayList<>(rules));
        events.fireRulesChanged();
    }
}
