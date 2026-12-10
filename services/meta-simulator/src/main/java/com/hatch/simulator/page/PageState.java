package com.hatch.simulator.page;

import com.hatch.simulator.SimulatorProperties;
import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.business.Template;
import com.hatch.simulator.phone.ChatMessage;
import com.hatch.simulator.template.Templates;
import com.hatch.simulator.webhook.Delivery;
import java.util.ArrayList;
import java.util.List;

// Everything the page shows: the app (like Meta's app dashboard), the businesses with the details Hatch asks for when
// connecting a number and their templates as they are now, the phone's messages (oldest first) and the delivery log
// (newest first).
record PageState(String appSecret, String webhookUrl, List<BusinessView> businesses, List<ChatMessage> messages, List<Delivery> deliveries) {

    static PageState from(SimulatorProperties simulator, Businesses businesses, Templates templates, List<ChatMessage> messages, List<Delivery> deliveries) {
        List<BusinessView> views = new ArrayList<>();
        for (Business business : businesses.all()) {
            views.add(BusinessView.from(business, businesses.isSubscribed(business), templates.of(business)));
        }
        return new PageState(simulator.appSecret(), simulator.webhookUrl(), views, messages, deliveries);
    }

    record BusinessView(String name, String wabaId, String phoneNumberId, String displayPhoneNumber, String accessToken, boolean subscribed, List<Template> templates) {

        static BusinessView from(Business business, boolean subscribed, List<Template> templates) {
            return new BusinessView(business.name(), business.wabaId(), business.phoneNumberId(), business.displayPhoneNumber(), business.accessToken(), subscribed, templates);
        }
    }
}
