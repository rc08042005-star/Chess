package server.websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsContext;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {

    private final Map<Integer, Map<WsContext, String>> connections =
            new ConcurrentHashMap<>();

    private final Gson gson = new Gson();

    public void add(int gameID, String username, WsContext context) {
        connections.computeIfAbsent(gameID,
                        id -> new ConcurrentHashMap<>())
                .put(context, username);
    }

    public void remove(int gameID, WsContext context) {
        var gameConnections = connections.get(gameID);

        if (gameConnections != null) {
            gameConnections.remove(context);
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

        for (var context : gameConnections.keySet()) {
            if (!context.session.isOpen()) {
                remove(gameID, context);
            } else if (!context.equals(excluded)) {
                send(context, message);
            }
        }
    }
}