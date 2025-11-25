package com.hld.mastery.day5;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.*;

@Component
public class LiveCricketHandler extends TextWebSocketHandler {
    
    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        
        // Send live updates every 5 seconds
        scheduler.scheduleAtFixedRate(() -> {
            CricketUpdate update = getCurrentScore();
            broadcastUpdate(update);
        }, 0, 5, TimeUnit.SECONDS);
    }
    
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }
    
    private void broadcastUpdate(CricketUpdate update) {
        String message = convertToJson(update);
        
        sessions.parallelStream().forEach(session -> {
            try {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(message));
                }
            } catch (IOException e) {
                sessions.remove(session);
            }
        });
    }
    
    private CricketUpdate getCurrentScore() {
        return new CricketUpdate(
            "IND vs AUS",
            "IND: 245/4 (45.2 overs)",
            "Kohli 89*, Pant 23*",
            "Run rate: 5.43"
        );
    }
    
    private String convertToJson(CricketUpdate update) {
        return String.format(
            "{\"match\":\"%s\",\"score\":\"%s\",\"batsmen\":\"%s\",\"runRate\":\"%s\"}",
            update.getMatch(), update.getScore(), update.getBatsmen(), update.getRunRate()
        );
    }
}