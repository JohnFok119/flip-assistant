package com.flipassistant.rs;

import com.flipassistant.config.FlipAssistantConfig;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

@Singleton
@Slf4j
public class FlipAssistantConfigRS extends ReactiveStateImpl<FlipAssistantConfig> {

    @Inject
    public FlipAssistantConfigRS(FlipAssistantConfig config) {
        super(config);
        registerListener(current -> log.debug("FlipAssistantConfigRS changed"));
    }
}
