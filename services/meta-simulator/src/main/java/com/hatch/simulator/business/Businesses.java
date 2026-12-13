package com.hatch.simulator.business;

import com.hatch.simulator.SimulatorProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

// The pretend businesses from application.yml, and which of them have subscribed Hatch's app to their webhooks.
// Subscriptions live in memory, so a restart forgets them (slice 2 keeps them in a file).
@Component
public class Businesses {

    private final List<Business> all;
    private final Map<String, Business> byToken = new HashMap<>();
    private final Map<String, Business> byPhoneNumberId = new HashMap<>();
    private final Set<String> subscribedWabaIds = ConcurrentHashMap.newKeySet();

    Businesses(SimulatorProperties simulator) {
        this.all = simulator.businesses();
        for (Business business : all) {
            byToken.put(business.accessToken(), business);
            byPhoneNumberId.put(business.phoneNumberId(), business);
        }
    }

    public List<Business> all() {
        return all;
    }

    public Optional<Business> findByAccessToken(String accessToken) {
        return Optional.ofNullable(byToken.get(accessToken));
    }

    public Business getByPhoneNumberId(String phoneNumberId) {
        Business business = byPhoneNumberId.get(phoneNumberId);
        if (business == null) throw new IllegalArgumentException("No pretend business has phone number ID " + phoneNumberId);
        return business;
    }

    public Business getByWabaId(String wabaId) {
        for (Business business : all) {
            if (business.wabaId().equals(wabaId)) return business;
        }
        throw new IllegalArgumentException("No pretend business has WhatsApp Business Account ID " + wabaId);
    }

    public Optional<Business> findByHookName(String hookName) {
        for (Business business : all) {
            if (business.hookName().equals(hookName)) return Optional.of(business);
        }
        return Optional.empty();
    }

    public void subscribe(Business business) {
        subscribedWabaIds.add(business.wabaId());
    }

    public boolean isSubscribed(Business business) {
        return subscribedWabaIds.contains(business.wabaId());
    }
}
