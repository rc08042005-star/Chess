
package client;

import com.google.gson.Gson;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import websocket.commands.UserGameCommand;
import websocket.messages.*;

public class WebSocketClient implements WebSocket.Listener,
        AutoCloseable {

    private final Gson gson = new Gson();
    private final Consumer<ServerMessage> handler;
    private final StringBuilder buffer = new StringBuilder();
    private final WebSocket socket;

    public WebSocketClient(String serverUrl,
                           Consumer<ServerMessage> handler) {
        this.handler = handler;

        String url = serverUrl
                .replaceFirst("^http:", "ws:")
                .replaceFirst("^https:", "wss:");

        socket = HttpClient.newHttpClient()
                .newWebSocketBuilder()
                .buildAsync(URI.create(url + "/ws"), this)
                .join();
    }

    public void send(UserGameCommand command) {
        socket.sendText(gson.toJson(command), true).join();
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(
            WebSocket webSocket,
            CharSequence data,
            boolean last) {

        buffer.append(data);

        if (last) {
            String json = buffer.toString();
            buffer.setLength(0);

            try {
                ServerMessage message =
                        gson.fromJson(json, ServerMessage.class);

                switch (message.getServerMessageType()) {
                    case LOAD_GAME -> handler.accept(
                            gson.fromJson(json,
                                    LoadGameMessage.class));

                    case ERROR -> handler.accept(
                            gson.fromJson(json,
                                    ErrorMessage.class));

                    case NOTIFICATION -> handler.accept(
                            gson.fromJson(json,
                                    NotificationMessage.class));
                }
            } catch (RuntimeException e) {
                System.out.println("Invalid server message.");
            }
        }

        webSocket.request(1);
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        System.out.println("WebSocket error: " + error.getMessage());
    }

    @Override
    public void close() {
        if (!socket.isOutputClosed()) {
            socket.sendClose(WebSocket.NORMAL_CLOSURE,
                    "Leaving game").join();
        }
    }
}
