package com.lumina;

import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polyline;

public class WireConnection {

    private LogicalGate sourceLogic;
    private LogicalGate targetLogic;
    private Polyline    line;
    private boolean     valid = false;

    private Circle sourcePinRef;
    private Circle targetPinRef;
    private Pane   canvasRef;

    public WireConnection(Pane canvas, Circle p1, Circle p2) {
        this.canvasRef = canvas;

        if (!(p1.getParent() instanceof GateNode g1) ||
            !(p2.getParent() instanceof GateNode g2)) return;

        PinType t1 = g1.getPinType(p1);
        PinType t2 = g2.getPinType(p2);

        if (t1 != PinType.OUTPUT || t2 != PinType.INPUT) return;

        sourceLogic  = g1.getLogic();
        targetLogic  = g2.getLogic();
        sourcePinRef = p1;
        targetPinRef = p2;

        targetLogic.addInput(sourceLogic);

        line = new Polyline();
        line.setStrokeWidth(2.5);
        canvas.getChildren().add(line);

        Runnable update = () -> {
            double x1 = p1.getParent().getLayoutX() + p1.getLayoutX();
            double y1 = p1.getParent().getLayoutY() + p1.getLayoutY();
            double x2 = p2.getParent().getLayoutX() + p2.getLayoutX();
            double y2 = p2.getParent().getLayoutY() + p2.getLayoutY();
            line.getPoints().setAll(x1, y1, x2, y1, x2, y2);
            updateColor();
        };

        update.run();

        p1.getParent().layoutXProperty().addListener((obs, o, n) -> update.run());
        p1.getParent().layoutYProperty().addListener((obs, o, n) -> update.run());
        p2.getParent().layoutXProperty().addListener((obs, o, n) -> update.run());
        p2.getParent().layoutYProperty().addListener((obs, o, n) -> update.run());

        line.setOnMouseEntered(e -> line.setStroke(Color.color(1, 0.3, 0.3)));
        line.setOnMouseExited(e  -> updateColor());

        valid = true;
    }

    public void updateColor() {
        if (sourceLogic != null && line != null)
            line.setStroke(sourceLogic.getValue() ? Color.WHITE : Color.color(0.3, 0.3, 0.3));
    }

    public void remove() {
        if (canvasRef != null && line != null)
            canvasRef.getChildren().remove(line);
        if (targetLogic != null && sourceLogic != null)
            targetLogic.getInputs().remove(sourceLogic);
    }

    public Polyline    getLine()      { return line; }
    public boolean     isValid()      { return valid; }
    public LogicalGate getSource()    { return sourceLogic; }
    public LogicalGate getTarget()    { return targetLogic; }
    public Circle      getSourcePin() { return sourcePinRef; }
    public Circle      getTargetPin() { return targetPinRef; }
}