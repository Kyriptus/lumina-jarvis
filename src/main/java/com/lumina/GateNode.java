package com.lumina;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javafx.geometry.Pos;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextInputDialog;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.Glow;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcTo;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.QuadCurveTo;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

public class GateNode extends Pane {

    private static final double WIDTH  = 80;
    private static final double HEIGHT = 60;

    private final Map<Circle, PinType> pinMap = new HashMap<>();
    private final LogicalGate          logic;

    private static final DropShadow NORMAL_GLOW = buildGlow(8,  0.3);
    private static final DropShadow HOVER_GLOW  = buildGlow(18, 0.9);

    //  FACTORIES

    public static GateNode create(String type) {
        String name = type;
        if (type.equals("INPUT") || type.equals("OUTPUT")) {
            TextInputDialog dialog = new TextInputDialog();
            dialog.setTitle("Lumina-Jarvis");
            dialog.setHeaderText("Enter a name for this " + type + " port:");
            dialog.setContentText("Name:");
            Optional<String> result = dialog.showAndWait();
            if (result.isEmpty()) return null;
            String entered = result.get().trim();
            name = entered.isEmpty() ? type : entered;
        }
        return new GateNode(type, name);
    }

    public static GateNode createProgrammatic(String type, String name) {
        return new GateNode(type, name);
    }

    //  CONSTRUCTOR
    private GateNode(String type, String name) {
        this.logic = new LogicalGate(type, name);
        setPrefSize(WIDTH + 20, HEIGHT);

        switch (type) {

            case "INPUT" -> {
                Rectangle body = new Rectangle(10, 0, WIDTH - 10, HEIGHT);
                styleShape(body);
                getChildren().add(body);
                addCenteredLabel(name, 10, 0, WIDTH - 10, HEIGHT);
                getChildren().add(createPin(WIDTH + 10, HEIGHT / 2, PinType.OUTPUT));
            }

            case "OUTPUT" -> {
                Rectangle body = new Rectangle(10, 0, WIDTH - 10, HEIGHT);
                styleShape(body);
                getChildren().add(body);
                addCenteredLabel(name, 10, 0, WIDTH - 10, HEIGHT);
                getChildren().add(createPin(0, HEIGHT / 2, PinType.INPUT));
            }

            case "AND", "NAND" -> {
                Path body = new Path(
                    new MoveTo(10, 0), new LineTo(50, 0),
                    new ArcTo(30, 30, 0, 50, HEIGHT, false, true),
                    new LineTo(10, HEIGHT), new ClosePath()
                );
                styleShape(body);
                getChildren().add(body);
                addCenteredLabel(type, 10, 0, 60, HEIGHT);
                addStandardPins();
                if (type.equals("NAND")) addBubble();
            }

            case "OR", "NOR" -> {
                Path body = new Path(
                    new MoveTo(20, 0),
                    new QuadCurveTo(75, HEIGHT / 2, 20, HEIGHT),
                    new QuadCurveTo(5, HEIGHT / 2, 20, 0)
                );
                styleShape(body);
                getChildren().add(body);
                addCenteredLabel(type, 15, 5, 50, HEIGHT - 10);
                addStandardPins();
                if (type.equals("NOR")) addBubble();
            }

            case "XOR" -> {
                Path backArc = new Path(
                    new MoveTo(10, 0), new QuadCurveTo(-5, HEIGHT / 2, 10, HEIGHT)
                );
                Path body = new Path(
                    new MoveTo(25, 0),
                    new QuadCurveTo(80, HEIGHT / 2, 25, HEIGHT),
                    new QuadCurveTo(10, HEIGHT / 2, 25, 0)
                );
                styleShape(backArc);
                styleShape(body);
                getChildren().addAll(backArc, body);
                addCenteredLabel("XOR", 20, 5, 50, HEIGHT - 10);
                addStandardPins();
            }

            case "NOT" -> {
                Polygon triangle = new Polygon(10.0, 0.0, 70.0, HEIGHT / 2, 10.0, HEIGHT);
                styleShape(triangle);
                getChildren().add(triangle);
                Circle bubble = new Circle(75, HEIGHT / 2, 5);
                bubble.setStroke(Color.WHITE);
                bubble.setFill(Color.TRANSPARENT);
                bubble.setStrokeWidth(2);
                getChildren().add(bubble);
                addCenteredLabel("NOT", 10, 5, 55, HEIGHT - 10);
                getChildren().addAll(
                    createPin(0, HEIGHT / 2, PinType.INPUT),
                    createPin(WIDTH + 10, HEIGHT / 2, PinType.OUTPUT)
                );
            }
        }

        setOnMouseEntered(e -> getChildren().stream()
            .filter(n -> n instanceof Shape)
            .forEach(n -> n.setEffect(HOVER_GLOW)));

        setOnMouseExited(e -> getChildren().stream()
            .filter(n -> n instanceof Shape)
            .forEach(n -> ((Shape) n).setEffect(NORMAL_GLOW)));
    }

    //  CONTEXT MENU
    public void attachDeleteMenu(Runnable onDelete) {
        ContextMenu menu = new ContextMenu();
        menu.setStyle("-fx-background-color:#111111;-fx-border-color:#333;-fx-border-radius:4;");
        MenuItem deleteItem = new MenuItem("🗑  Delete Gate");
        deleteItem.setStyle("-fx-text-fill:#ff6666;-fx-background-color:transparent;");
        if (onDelete != null) deleteItem.setOnAction(e -> onDelete.run());
        menu.getItems().add(deleteItem);
        setOnContextMenuRequested(e -> menu.show(this, e.getScreenX(), e.getScreenY()));
    }

    //  INTERNAL HELPERS
    private void addCenteredLabel(String text, double x, double y, double w, double h) {
        Label label = new Label(text);
        label.setFont(Font.font("Monospace", FontWeight.BOLD, 13));
        label.setTextFill(Color.WHITE);
        label.setAlignment(Pos.CENTER);
        label.setLayoutX(x);
        label.setLayoutY(y);
        label.setPrefSize(w, h);
        DropShadow glow = new DropShadow(6, Color.WHITE);
        glow.setInput(new Glow(0.4));
        label.setEffect(glow);
        label.setMouseTransparent(true);
        getChildren().add(label);
    }

    private void addStandardPins() {
        getChildren().addAll(
            createPin(0, HEIGHT * 0.3, PinType.INPUT),
            createPin(0, HEIGHT * 0.7, PinType.INPUT),
            createPin(WIDTH + 10, HEIGHT / 2, PinType.OUTPUT)
        );
    }

    private void addBubble() {
        Circle bubble = new Circle(WIDTH + 5, HEIGHT / 2, 5);
        bubble.setStroke(Color.WHITE);
        bubble.setFill(Color.TRANSPARENT);
        bubble.setStrokeWidth(2);
        getChildren().add(bubble);
    }

    private void styleShape(Shape shape) {
        shape.setStroke(Color.WHITE);
        shape.setFill(Color.TRANSPARENT);
        shape.setStrokeWidth(2);
        shape.setEffect(NORMAL_GLOW);
        shape.setMouseTransparent(true);
    }

    private Circle createPin(double x, double y, PinType type) {
        Circle c = new Circle(5, Color.WHITE);
        c.setLayoutX(x);
        c.setLayoutY(y);
        c.setEffect(new DropShadow(6, Color.WHITE));
        pinMap.put(c, type);
        return c;
    }

    private static DropShadow buildGlow(double radius, double glowLevel) {
        DropShadow ds = new DropShadow(radius, Color.WHITE);
        ds.setInput(new Glow(glowLevel));
        return ds;
    }

    //  ACCESSORS
    public LogicalGate getLogic()       { return logic; }
    public PinType getPinType(Circle c) { return pinMap.get(c); }
    public Set<Circle> getPins()        { return pinMap.keySet(); }
}