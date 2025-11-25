package com.hld.mastery.day2;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;

class SLAMonitorTest {
    
    @Test
    void testUptimeCalculation() {
        SLAMonitor monitor = new SLAMonitor(new SimpleMeterRegistry());
        
        Duration monthDuration = Duration.ofDays(30);
        Duration downtime = Duration.ofMinutes(43);
        
        double uptime = monitor.calculateUptime(monthDuration, downtime);
        
        assertTrue(uptime >= 99.9);
        assertTrue(uptime < 100.0);
    }
    
    @Test
    void testSLOViolationRecording() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SLAMonitor monitor = new SLAMonitor(registry);
        
        monitor.recordMessageDelivery(Duration.ofMillis(150));
        
        double violationCount = registry.counter("chat.slo.violation", "type", "latency").count();
        assertEquals(1.0, violationCount);
    }
}