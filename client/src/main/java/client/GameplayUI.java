
package client;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPiece;
import chess.ChessPosition;

import java.util.Collection;
import java.util.Locale;
import java.util.Scanner;

import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.*;

public class GameplayUI {

    private final Scanner scanner;
    private final String authToken;
    private final int gameID;
    private final String serverUrl;
    private final ChessGame.TeamColor perspective;
    private final boolean observer;

    private final ChessBoardRenderer renderer =
            new ChessBoardRenderer();

    private volatile ChessGame game;
    private WebSocketClient socket;

    public GameplayUI(String serverUrl,
                      Scanner scanner,
                      String authToken,
                      int gameID,
                      ChessGame.TeamColor perspective,
                      boolean observer) {

        this.serverUrl = serverUrl;
        this.scanner = scanner;
        this.authToken = authToken;
        this.gameID = gameID;
        this.perspective = perspective;
        this.observer = observer;
    }

    public void run() {
        try (WebSocketClient connection =
                     new WebSocketClient(
                             serverUrl, this::handleMessage)) {

            socket = connection;

            send(UserGameCommand.CommandType.CONNECT);
            printHelp();

            while (true) {
                System.out.print("\n[GAMEPLAY] >>> ");

                if (!scanner.hasNextLine()) {
                    send(UserGameCommand.CommandType.LEAVE);
                    return;
                }

                String command = scanner.nextLine()
                        .trim()
                        .toLowerCase(Locale.ROOT);

                switch (command) {
                    case "help" -> printHelp();
                    case "redraw" -> redraw();
                    case "move" -> makeMove();
                    case "highlight" -> highlight();
                    case "resign" -> resign();

                    case "leave" -> {
                        send(UserGameCommand.CommandType.LEAVE);
                        return;
                    }

                    default -> System.out.println(
                            "Unknown command. Type help.");
                }
            }

        } catch (RuntimeException e) {
            System.out.println(
                    "Gameplay connection error: "
                            + e.getMessage());
        }
    }

    private void send(UserGameCommand.CommandType type) {
        socket.send(new UserGameCommand(
                type, authToken, gameID));
    }

    private void handleMessage(ServerMessage message) {
        switch (message.getServerMessageType()) {

            case LOAD_GAME -> {
                game = ((LoadGameMessage) message).getGame();
                redraw();
            }

            case ERROR -> System.out.println(
                    ((ErrorMessage) message).getErrorMessage());

            case NOTIFICATION -> System.out.println(
                    ((NotificationMessage) message).getMessage());
        }
    }

    private void redraw() {
        ChessGame current = game;

        if (current == null) {
            System.out.println("Waiting for game data.");
            return;
        }

        renderer.drawBoard(current.getBoard(), perspective);

        System.out.println(
                "Current turn: " + current.getTeamTurn());

        if (current.isGameOver()) {
            System.out.println("Game over.");
        }
    }

    private void makeMove() {
        if (observer) {
            System.out.println("Observers cannot make moves.");
            return;
        }

        if (game == null) {
            System.out.println("Waiting for game data.");
            return;
        }

        try {
            ChessPosition start =
                    parsePosition(prompt("Starting square: "));

            ChessPosition end =
                    parsePosition(prompt("Ending square: "));

            ChessPiece.PieceType promotion = null;

            ChessPiece piece = game.getBoard().getPiece(start);

            if (piece != null
                    && piece.getPieceType()
                    == ChessPiece.PieceType.PAWN
                    && (end.getRow() == 8 || end.getRow() == 1)) {

                promotion = selectPromotion();
            }

            ChessMove move = new ChessMove(
                    start, end, promotion);

            socket.send(new MakeMoveCommand(
                    authToken, gameID, move));

        } catch (IllegalArgumentException e) {
            System.out.println("Invalid move: " + e.getMessage());
        }
    }

    private ChessPiece.PieceType selectPromotion() {
        String input = prompt(
                "Promote to QUEEN, ROOK, BISHOP or KNIGHT: ")
                .toUpperCase(Locale.ROOT);

        return switch (input) {
            case "Q", "QUEEN" -> ChessPiece.PieceType.QUEEN;
            case "R", "ROOK" -> ChessPiece.PieceType.ROOK;
            case "B", "BISHOP" -> ChessPiece.PieceType.BISHOP;
            case "N", "KNIGHT" -> ChessPiece.PieceType.KNIGHT;

            default -> throw new IllegalArgumentException(
                    "Invalid promotion piece.");
        };
    }

    private void highlight() {
        ChessGame current = game;

        if (current == null) {
            System.out.println("Waiting for game data.");
            return;
        }

        try {
            ChessPosition position = parsePosition(
                    prompt("Piece square: "));

            Collection<ChessMove> moves =
                    current.validMoves(position);

            if (moves == null) {
                System.out.println("No piece at that square.");
                return;
            }

            renderer.drawHighlightedBoard(
                    current.getBoard(),
                    perspective,
                    position,
                    moves);

        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
        }
    }

    private void resign() {
        if (observer) {
            System.out.println("Observers cannot resign.");
            return;
        }

        String answer = prompt(
                "Are you sure you want to resign? (yes/no): ");

        if (answer.equalsIgnoreCase("yes")
                || answer.equalsIgnoreCase("y")) {

            send(UserGameCommand.CommandType.RESIGN);

        } else {
            System.out.println("Resignation cancelled.");
        }
    }

    private ChessPosition parsePosition(String input) {
        input = input.trim().toLowerCase(Locale.ROOT);

        if (!input.matches("[a-h][1-8]")) {
            throw new IllegalArgumentException(
                    "Enter a square such as e2 or a7.");
        }

        int column = input.charAt(0) - 'a' + 1;
        int row = input.charAt(1) - '0';

        return new ChessPosition(row, column);
    }

    private String prompt(String message) {
        System.out.print(message);

        if (!scanner.hasNextLine()) {
            throw new IllegalArgumentException("No input.");
        }

        return scanner.nextLine().trim();
    }

    private void printHelp() {
        System.out.println("""
                Gameplay commands:
                  help      - Show available commands
                  redraw    - Redraw the chessboard
                  move      - Make a chess move
                  highlight - Highlight legal moves
                  resign    - Resign from the game
                  leave     - Return to the main menu
                """);
    }
}
