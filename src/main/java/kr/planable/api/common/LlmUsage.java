package kr.planable.api.common;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

@Component
@RequestScope
public class LlmUsage {

    private boolean used;

    public void mark() {
        used = true;
    }

    public boolean used() {
        return used;
    }
}