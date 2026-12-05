package server.websocket;

import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsMessageContext;
import model.AuthData;
import model.GameData;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;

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
                case CONNECT -> connect(context, command);
                case MAKE_MOVE -> sendError(context, "Move not implemented");
                case LEAVE -> sendError(context, "Leave not implemented");
                case RESIGN -> sendError(context, "Resign not implemented");
            }

        } catch (Exception e) {
            sendError(context, "Invalid request");
        }
    }

    private void connect(WsMessageContext context,
                         UserGameCommand command)
            throws DataAccessException {

        if (command.getAuthToken() == null) {
            sendError(context, "Unauthorized");
            return;
        }

        AuthData auth = authDAO.getAuth(command.getAuthToken());

        if (auth == null) {
            sendError(context, "Unauthorized");
            return;
        }

        if (command.getGameID() == null) {
            sendError(context, "Invalid game ID");
            return;
        }

        GameData game = gameDAO.getGame(command.getGameID());

        if (game == null) {
            sendError(context, "Game not found");
            return;
        }

        String username = auth.username();
        String role;

        if (username.equals(game.whiteUsername())) {
            role = "WHITE";
        } else if (username.equals(game.blackUsername())) {
            role = "BLACK";
        } else {
            role = "observer";
        }

        connections.add(game.gameID(), username, context);

        connections.send(context,
                new LoadGameMessage(game.game()));

        connections.broadcast(
                game.gameID(),
                context,
                new NotificationMessage(
                        username + " joined the game as " + role));
    }

    private void sendError(WsMessageContext context, String message) {
        connections.send(context,
                new ErrorMessage("Error: " + message));
    }
}