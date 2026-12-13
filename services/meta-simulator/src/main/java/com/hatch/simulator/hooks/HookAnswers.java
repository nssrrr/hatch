package com.hatch.simulator.hooks;

import com.hatch.simulator.business.Business;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

// The answer each pretend business's system gives, by its hook name. In memory, like the rest of the simulator: a
// restart puts every one back to 200 {}.
@Component
public class HookAnswers {

    private final Map<String, HookAnswer> byHookName = new ConcurrentHashMap<>();

    public HookAnswer of(Business business) {
        return byHookName.getOrDefault(business.hookName(), HookAnswer.OK);
    }

    public HookAnswer set(Business business, HookAnswer answer) {
        byHookName.put(business.hookName(), answer);
        return answer;
    }
}
