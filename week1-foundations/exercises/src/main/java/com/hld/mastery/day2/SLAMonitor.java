package com.hld.mastery.day2;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;
import java.time.Duration;

@Component
public class SLAMonitor {
    private final MeterRegistry meterRegistry;
    private final Timer responseTimer;
    
    public SLAMonitor(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.responseTimer = Timer.builder("chat.message.response.time")
            .description("Message delivery response time")
            .register(meterRegistry);
    }
    
    public void recordMessageDelivery(Duration responseTime) {
        responseTimer.record(responseTime);
        
        if (responseTime.toMillis() > 100) {
            meterRegistry.counter("chat.slo.violation", "type", "latency").increment();
        }
    }
    
    public double calculateUptime(Duration totalTime, Duration downtime) {
        return ((double) (totalTime.toMillis() - downtime.toMillis()) / totalTime.toMillis()) * 100;
    }
}