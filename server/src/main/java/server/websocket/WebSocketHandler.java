package server.websocket;

import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;

public class WebSocketHandler {

    private final AuthDAO authDAO;
    private final GameDAO gameDAO;

    private final ConnectionManager connections =
            new ConnectionManager();

    private final Gson gson = new Gson();

    public WebSocketHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }

    public void onMessage(WsMessageContext context) {
        try {
            UserGameCommand command = gson.fromJson(
                    context.message(), UserGameCommand.class);

            if (command == null || command.getCommandType() == null) {
                sendError(context, "Invalid command");
                return;
            }

            switch (command.getCommandType()) {
                case CONNECT -> sendError(context, "Connect not implemented");
                case MAKE_MOVE -> sendError(context, "Move not implemented");
                case LEAVE -> sendError(context, "Leave not implemented");
                case RESIGN -> sendError(context, "Resign not implemented");
            }

        } catch (Exception e) {
            sendError(context, "Invalid request");
        }
    }

    private void sendError(WsMessageContext context, String message) {
        connections.send(context,
                new ErrorMessage("Error: " + message));
    }
}