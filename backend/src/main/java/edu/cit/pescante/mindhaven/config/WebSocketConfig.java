package edu.cit.pescante.mindhaven.config;

import edu.cit.pescante.mindhaven.chat.MindHavenWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final MindHavenWebSocketHandler webSocketHandler;
    private final AppProperties appProperties;

    public WebSocketConfig(MindHavenWebSocketHandler webSocketHandler, AppProperties appProperties) {
        this.webSocketHandler = webSocketHandler;
        this.appProperties = appProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        String[] origins = appProperties.getCors().getAllowedOriginList().toArray(new String[0]);
        registry.addHandler(webSocketHandler, "/api/v1/ws")
                .setAllowedOrigins(origins);
    }
}
