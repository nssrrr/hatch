package com.hatch.simulator.page;

import com.hatch.simulator.SimulatorProperties;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.business.Template;
import com.hatch.simulator.phone.CustomerMessage;
import com.hatch.simulator.phone.Phone;
import com.hatch.simulator.template.TemplateReviews;
import com.hatch.simulator.template.Templates;
import com.hatch.simulator.webhook.Delivery;
import com.hatch.simulator.webhook.DeliveryLog;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// The simulator page's own API, behind its login. POSTs only take JSON: that's what keeps other sites from posting here
// (see SecurityConfig), so keep "consumes" on every one.
@RestController
@RequestMapping("/sim/api")
class PageController {

    private final SimulatorProperties simulator;
    private final Businesses businesses;
    private final Templates templates;
    private final TemplateReviews templateReviews;
    private final Phone phone;
    private final DeliveryLog deliveries;

    PageController(SimulatorProperties simulator, Businesses businesses, Templates templates, TemplateReviews templateReviews, Phone phone, DeliveryLog deliveries) {
        this.simulator = simulator;
        this.businesses = businesses;
        this.templates = templates;
        this.templateReviews = templateReviews;
        this.phone = phone;
        this.deliveries = deliveries;
    }

    @GetMapping("/state")
    PageState state() {
        return PageState.from(simulator, businesses, templates, phone.messages(), deliveries.newestFirst());
    }

    @PostMapping(path = "/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
    Delivery send(@RequestBody CustomerMessage message) {
        return phone.send(message);
    }

    // The page calls this while the customer's chat is on screen, which is when WhatsApp marks messages read
    @PostMapping(path = "/chats/read", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@RequestBody OpenChat chat) {
        phone.read(chat.phoneNumberId(), chat.customerWaId());
    }

    // Meta approves, rejects or pauses a template, and tells Hatch with a webhook
    @PostMapping(path = "/templates/{templateId}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    Delivery review(@PathVariable String templateId, @RequestBody Review review) {
        return templateReviews.review(templateId, review.status(), review.rejectedReason());
    }

    // The business submits a new template, which waits for review
    @PostMapping(path = "/templates", consumes = MediaType.APPLICATION_JSON_VALUE)
    Template submit(@RequestBody Submission submission) {
        return templateReviews.submit(submission.wabaId(), submission.name(), submission.language(), submission.category(), submission.body());
    }

    record OpenChat(String phoneNumberId, String customerWaId) {
    }

    record Review(String status, String rejectedReason) {
    }

    record Submission(String wabaId, String name, String language, String category, String body) {
    }
}
