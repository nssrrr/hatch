package com.hatch.platform.activity;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/activity")
class ActivityController {

    private final ActivityService activity;

    ActivityController(ActivityService activity) {
        this.activity = activity;
    }

    @GetMapping
    List<ActivityItemDto> newest() {
        return activity.newest();
    }

    @GetMapping("/numbers")
    ActivityNumbersDto numbers() {
        return activity.numbers();
    }
}
