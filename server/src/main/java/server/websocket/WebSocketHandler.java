
package server.websocket;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import dataaccess.DataAccessException;
import io.javalin.websocket.WsMessageContext;
import model.AuthData;
import model.GameData;
import websocket.commands.UserGameCommand;
import websocket.commands.MakeMoveCommand;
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

    public synchronized void onMessage(WsMessageContext context) {
        try {
            UserGameCommand command = gson.fromJson(
                    context.message(), UserGameCommand.class);

            if (command == null || command.getCommandType() == null) {
                sendError(context, "Invalid command");
                return;
            }

            switch (command.getCommandType()) {
                case CONNECT -> connect(context, command);

                case MAKE_MOVE -> makeMove(context,
                        gson.fromJson(context.message(),
                                MakeMoveCommand.class));

                case LEAVE -> leave(context, command);

                case RESIGN -> resign(context, command);
            }

        } catch (Exception e) {
            sendError(context, "Invalid request");
        }
    }

    private AuthData authenticate(UserGameCommand command)
            throws DataAccessException {

        if (command.getAuthToken() == null) {
            throw new IllegalArgumentException("Unauthorized");
        }

        AuthData auth = authDAO.getAuth(command.getAuthToken());

        if (auth == null) {
            throw new IllegalArgumentException("Unauthorized");
        }

        return auth;
    }

    private GameData findGame(UserGameCommand command)
            throws DataAccessException {

        if (command.getGameID() == null) {
            throw new IllegalArgumentException("Invalid game ID");
        }

        GameData game = gameDAO.getGame(command.getGameID());

        if (game == null) {
            throw new IllegalArgumentException("Game not found");
        }

        return game;
    }

    private ChessGame.TeamColor getPlayerColor(
            GameData game, String username) {

        if (username.equals(game.whiteUsername())) {
            return ChessGame.TeamColor.WHITE;
        }

        if (username.equals(game.blackUsername())) {
            return ChessGame.TeamColor.BLACK;
        }

        return null;
    }

    private void connect(WsMessageContext context,
                         UserGameCommand command)
            throws DataAccessException {

        AuthData auth = authenticate(command);
        GameData game = findGame(command);

        String username = auth.username();

        ChessGame.TeamColor color =
                getPlayerColor(game, username);

        String role = color == null
                ? "observer" : color.toString();

        connections.add(game.gameID(), username, context);

        connections.send(context,
                new LoadGameMessage(game.game()));

        connections.broadcast(
                game.gameID(),
                context,
                new NotificationMessage(
                        username + " joined the game as " + role));
    }

    private void makeMove(WsMessageContext context,
                          MakeMoveCommand command)
            throws DataAccessException {

        AuthData auth = authenticate(command);
        GameData data = findGame(command);

        ChessGame game = data.game();

        ChessGame.TeamColor color =
                getPlayerColor(data, auth.username());

        if (color == null) {
            sendError(context, "Observers cannot make moves");
            return;
        }

        if (game.isGameOver()
                || game.isInCheckmate(game.getTeamTurn())
                || game.isInStalemate(game.getTeamTurn())) {

            sendError(context, "Game is already over");
            return;
        }

        if (color != game.getTeamTurn()) {
            sendError(context, "It is not your turn");
            return;
        }

        ChessMove move = command.getMove();

        if (move == null) {
            sendError(context, "Invalid move");
            return;
        }

        try {
            game.makeMove(move);
        } catch (InvalidMoveException e) {
            sendError(context, "Invalid move");
            return;
        }

        ChessGame.TeamColor nextTurn = game.getTeamTurn();

        String status = null;

        if (game.isInCheckmate(nextTurn)) {
            game.setGameOver(true);
            status = nextTurn + " is in checkmate";
        } else if (game.isInStalemate(nextTurn)) {
            game.setGameOver(true);
            status = "Game ended in stalemate";
        } else if (game.isInCheck(nextTurn)) {
            status = nextTurn + " is in check";
        }

        gameDAO.updateGame(data);

        connections.broadcast(
                data.gameID(),
                null,
                new LoadGameMessage(game));

        String moveDescription = auth.username()
                + " moved from "
                + positionName(move.getStartPosition())
                + " to "
                + positionName(move.getEndPosition());

        connections.broadcast(
                data.gameID(),
                context,
                new NotificationMessage(moveDescription));

        if (status != null) {
            String player = nextTurn == ChessGame.TeamColor.WHITE
                    ? data.whiteUsername()
                    : data.blackUsername();

            if (player != null) {
                status = player + ": " + status;
            }

            connections.broadcast(
                    data.gameID(),
                    null,
                    new NotificationMessage(status));
        }
    }

    private String positionName(ChessPosition position) {
        char column = (char) ('a' + position.getColumn() - 1);
        return String.valueOf(column) + position.getRow();
    }

    private void leave(WsMessageContext context,
                       UserGameCommand command)
            throws DataAccessException {

        AuthData auth = authenticate(command);
        GameData data = findGame(command);

        String username = auth.username();

        String white = data.whiteUsername();
        String black = data.blackUsername();

        if (username.equals(white)) {
            white = null;
        }

        if (username.equals(black)) {
            black = null;
        }

        GameData updated = new GameData(
                data.gameID(),
                white,
                black,
                data.gameName(),
                data.game());

        gameDAO.updateGame(updated);

        connections.remove(data.gameID(), context);

        connections.broadcast(
                data.gameID(),
                context,
                new NotificationMessage(
                        username + " left the game"));
    }

    private void resign(WsMessageContext context,
                        UserGameCommand command)
            throws DataAccessException {

        AuthData auth = authenticate(command);
        GameData data = findGame(command);

        ChessGame.TeamColor color =
                getPlayerColor(data, auth.username());

        if (color == null) {
            sendError(context, "Observers cannot resign");
            return;
        }

        ChessGame game = data.game();

        if (game.isGameOver()
                || game.isInCheckmate(game.getTeamTurn())
                || game.isInStalemate(game.getTeamTurn())) {

            sendError(context, "Game is already over");
            return;
        }

        game.setGameOver(true);

        gameDAO.updateGame(data);

        connections.broadcast(
                data.gameID(),
                null,
                new NotificationMessage(
                        auth.username() + " resigned. Game over."));
    }

    private void sendError(WsMessageContext context,
                           String message) {

        connections.send(context,
                new ErrorMessage("Error: " + message));
    }
}
