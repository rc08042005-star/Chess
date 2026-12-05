
package server.websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsContext;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {

    private final Map<Integer, Map<String, WsContext>> connections =
            new ConcurrentHashMap<>();

    private final Gson gson = new Gson();

    public void add(int gameID, String username, WsContext context) {
        connections.computeIfAbsent(gameID,
                        id -> new ConcurrentHashMap<>())
                .put(context.sessionId(), context);
    }

    public void remove(int gameID, WsContext context) {
        var gameConnections = connections.get(gameID);

        if (gameConnections != null) {
            gameConnections.remove(context.sessionId());
        }
    }

    public void send(WsContext context, ServerMessage message) {
        if (context.session.isOpen()) {
            context.send(gson.toJson(message));
        }
    }

    public void broadcast(int gameID, WsContext excluded,
                          ServerMessage message) {

        var gameConnections = connections.get(gameID);

        if (gameConnections == null) {
            return;
        }

        for (var context : gameConnections.values()) {
            if (!context.session.isOpen()) {
                remove(gameID, context);
            } else if (excluded == null ||
                    !context.sessionId().equals(excluded.sessionId())) {
                send(context, message);
            }
        }
    }
}
