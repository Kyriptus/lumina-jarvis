package com.lumina;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javafx.animation.AnimationTimer;
import javafx.animation.FadeTransition;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.Glow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.util.Duration;

public class Main extends Application {

    private static final String BG_DARK      = "#080808";
    private static final String BG_PANEL     = "#0e0e0e";
    private static final String BG_SECTION   = "#111111";
    private static final String NEON_WHITE   = "#ffffff";
    private static final String NEON_DIM     = "#3a3a3a";
    private static final String NEON_MID     = "#666666";
    private static final String BORDER_COLOR = "#222222";
    private static final String ACCENT_TOOLS = "#3a8fff";
    private static final String ACCENT_GATES = "#a0ff70";
    private static final String ACCENT_GEN   = "#ff9f40";
    private static final String ACCENT_ANAL  = "#cc66ff";

    private static final int    RAIL_W      = 148;
    private static final int    GRID_SIZE   = 25;
    private static final double SNAP_RADIUS = 18;

    private ToolMode currentMode = ToolMode.SELECT;
    private Circle   startPin    = null;

    private final List<Circle>         allPins      = new ArrayList<>();
    private final List<LogicalGate>    logicalGates = new ArrayList<>();
    private final List<WireConnection> wires        = new ArrayList<>();
    private final List<GateNode>       gateNodes    = new ArrayList<>();

    private Pane  drawingLayer;
    private Pane  floatingLayer;
    private Label toolIndicator;
    private Label statusGates;
    private Label statusWires;
    private Label statusMode;

    private double pulsePhase = 0;

    private GateNode dragTarget = null;
    private double   dragOffX   = 0;
    private double   dragOffY   = 0;
    private boolean  wasDragged = false;

    private final Map<ToolMode, Label> toolButtons = new HashMap<>();
    private Label activeRailBtn = null;

    private static final int    MAX_SNAPSHOTS   = 50;
    private final List<boolean[]> waveformHistory = new ArrayList<>();
    private final List<String>    waveformLabels  = new ArrayList<>();

    private static final int MAX_HISTORY = 50;

    private static class CircuitSnapshot {
        final List<String[]> gates;
        final List<String[]> connections;

        CircuitSnapshot(List<String[]> gates, List<String[]> connections) {
            this.gates       = gates;
            this.connections = connections;
        }
    }

    private final List<CircuitSnapshot> undoStack = new ArrayList<>();
    private final List<CircuitSnapshot> redoStack = new ArrayList<>();
    private boolean suppressSnapshot = false;

    //  APPLICATION ENTRY
    @Override
    public void start(Stage stage) {
        BorderPane mainUI = buildMainUI();
        StackPane  root   = new StackPane(mainUI);
        Scene      scene  = new Scene(root, 1100, 720);

        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE || e.getCode() == KeyCode.S) setMode(ToolMode.SELECT);
            else if (e.getCode() == KeyCode.W)  setMode(ToolMode.WIRE);
            else if (e.getCode() == KeyCode.D)  setMode(ToolMode.DELETE);

            else if (e.getCode() == KeyCode.Z
                    && e.isShortcutDown() && !e.isShiftDown()) undo();

            else if ((e.getCode() == KeyCode.Y && e.isShortcutDown())
                    || (e.getCode() == KeyCode.Z && e.isShortcutDown() && e.isShiftDown())) redo();
        });

        stage.setTitle("Lumina-Jarvis");
        stage.setScene(scene);
        stage.setMinWidth(800);
        stage.setMinHeight(560);
        stage.show();

        Platform.runLater(() -> playIntro(root));
    }

    //  MAIN UI
    private BorderPane buildMainUI() {
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color:" + BG_DARK + ";");
        root.setTop(buildTopBar());
        root.setLeft(buildIconRail());
        root.setBottom(buildStatusBar());

        Canvas gridCanvas = new Canvas();
        drawingLayer  = new Pane();
        floatingLayer = new Pane();
        drawingLayer.setStyle("-fx-background-color:rgba(0,0,0,0.01);");
        floatingLayer.setPickOnBounds(false);

        StackPane canvasStack = new StackPane(gridCanvas, drawingLayer, floatingLayer);
        root.setCenter(canvasStack);

        gridCanvas.widthProperty().bind(canvasStack.widthProperty());
        gridCanvas.heightProperty().bind(canvasStack.heightProperty());

        new AnimationTimer() {
            @Override public void handle(long now) {
                pulsePhase += 0.018;
                drawGrid(gridCanvas);
            }
        }.start();

        drawingLayer.setOnMousePressed(e -> {
            dragTarget = null;
            wasDragged = false;
            if (e.getButton() == MouseButton.PRIMARY && currentMode == ToolMode.SELECT) {
                for (int i = gateNodes.size() - 1; i >= 0; i--) {
                    GateNode g = gateNodes.get(i);
                    if (g.getBoundsInParent().contains(e.getX(), e.getY())) {
                        dragTarget = g;
                        dragOffX   = e.getX() - g.getLayoutX();
                        dragOffY   = e.getY() - g.getLayoutY();
                        break;
                    }
                }
            }
        });

        drawingLayer.setOnMouseDragged(e -> {
            if (dragTarget == null) return;
            if (!wasDragged) pushSnapshot();
            wasDragged = true;
            double newX = Math.round((e.getX() - dragOffX) / GRID_SIZE) * GRID_SIZE;
            double newY = Math.round((e.getY() - dragOffY) / GRID_SIZE) * GRID_SIZE;
            dragTarget.setLayoutX(newX);
            dragTarget.setLayoutY(newY);
        });

        drawingLayer.setOnMouseReleased(e -> dragTarget = null);

        drawingLayer.setOnMouseClicked(e -> {
            if (wasDragged) { wasDragged = false; return; }
            double x = e.getX(), y = e.getY();
            if (e.getButton() == MouseButton.SECONDARY) { handleDeleteClick(x, y); return; }
            if (e.getButton() != MouseButton.PRIMARY)    return;
            switch (currentMode) {
                case WIRE   -> handleWireClick(x, y);
                case DELETE -> handleDeleteClick(x, y);
                case SELECT -> handleSelectClick(x, y);
            }
        });

        return root;
    }

    //  CLICK HANDLERS
    private void handleSelectClick(double x, double y) {
        for (int i = gateNodes.size() - 1; i >= 0; i--) {
            GateNode g = gateNodes.get(i);
            if (!g.getBoundsInParent().contains(x, y)) continue;
            if (g.getLogic().getType().equals("INPUT")) {
                pushSnapshot();
                g.getLogic().setValue(!g.getLogic().getValue());
                simulate();
            }
            return;
        }
    }

    private void handleWireClick(double x, double y) {
        Circle pin = findNearbyPin(x, y);
        if (pin == null) return;
        if (startPin == null) {
            startPin = pin;
            pin.setFill(Color.YELLOW);
            pin.setRadius(7);
        } else {
            startPin.setFill(Color.WHITE);
            startPin.setRadius(5);
            pushSnapshot();
            WireConnection wire = new WireConnection(drawingLayer, startPin, pin);
            if (wire.isValid()) { wires.add(wire); simulate(); }
            startPin = null;
            updateStatus();
        }
    }

    private void handleDeleteClick(double x, double y) {
        Iterator<WireConnection> wi = wires.iterator();
        while (wi.hasNext()) {
            WireConnection w = wi.next();
            if (w.getLine() != null && w.getLine().getBoundsInParent().contains(x, y)) {
                pushSnapshot();
                w.remove(); wi.remove(); simulate(); updateStatus(); return;
            }
        }
        Iterator<GateNode> gi = gateNodes.iterator();
        while (gi.hasNext()) {
            GateNode gate = gi.next();
            if (gate.getBoundsInParent().contains(x, y)) {
                pushSnapshot();
                removeGate(gate, gi); updateStatus(); return;
            }
        }
    }

    private void removeGate(GateNode gate, Iterator<GateNode> gi) {
        Iterator<WireConnection> wi = wires.iterator();
        while (wi.hasNext()) {
            WireConnection w = wi.next();
            if (gate.getPins().contains(w.getSourcePin()) ||
                gate.getPins().contains(w.getTargetPin())) {
                w.remove(); wi.remove();
            }
        }
        allPins.removeAll(gate.getPins());
        logicalGates.remove(gate.getLogic());
        drawingLayer.getChildren().remove(gate);
        if (gi != null) gi.remove(); else gateNodes.remove(gate);
        simulate();
    }

    //  TOP BAR
    private HBox buildTopBar() {
        HBox bar = new HBox(12);
        bar.setPrefHeight(44);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(0, 20, 0, 18));
        bar.setStyle(
            "-fx-background-color:" + BG_PANEL + ";" +
            "-fx-border-color:" + BORDER_COLOR + ";-fx-border-width:0 0 1 0;"
        );

        Label logo = new Label("⬡  LUMINA-JARVIS");
        logo.setFont(Font.font("Monospace", FontWeight.BOLD, 15));
        logo.setStyle("-fx-text-fill:" + NEON_WHITE + ";");
        DropShadow glow = new DropShadow(10, Color.WHITE);
        glow.setInput(new Glow(0.5));
        logo.setEffect(glow);

        Label ver = new Label("v2.0");
        ver.setFont(Font.font("Monospace", 9));
        ver.setStyle("-fx-text-fill:" + NEON_DIM + ";-fx-padding:2 5 2 5;" +
                "-fx-border-color:#2a2a2a;-fx-border-radius:3;-fx-background-radius:3;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label hints = new Label("S = SELECT   W = WIRE   D = DELETE   Ctrl+Z = UNDO   Ctrl+Y = REDO");
        hints.setFont(Font.font("Monospace", 9));
        hints.setStyle("-fx-text-fill:" + NEON_DIM + ";");

        toolIndicator = new Label("●  SELECT");
        toolIndicator.setFont(Font.font("Monospace", FontWeight.BOLD, 11));
        toolIndicator.setStyle("-fx-text-fill:" + ACCENT_TOOLS + ";");

        bar.getChildren().addAll(logo, ver, spacer, hints, toolIndicator);
        return bar;
    }

    //  STATUS BAR (bottom)
    private HBox buildStatusBar() {
        HBox bar = new HBox(20);
        bar.setPrefHeight(26);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(0, 16, 0, 16));
        bar.setStyle(
            "-fx-background-color:" + BG_PANEL + ";" +
            "-fx-border-color:" + BORDER_COLOR + ";-fx-border-width:1 0 0 0;"
        );

        statusGates = statusLabel("GATES: 0");
        statusWires = statusLabel("WIRES: 0");
        statusMode  = statusLabel("MODE: SELECT");

        Label undo = statusLabel("Ctrl+Z = UNDO");
        Label redo = statusLabel("Ctrl+Y = REDO");

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        Label copy = statusLabel("LUMINA-JARVIS  ©  2025");

        bar.getChildren().addAll(statusGates, sep(), statusWires, sep(), statusMode,
                sp, undo, sep(), redo, sep(), copy);
        return bar;
    }

    private Label statusLabel(String text) {
        Label l = new Label(text);
        l.setFont(Font.font("Monospace", 9));
        l.setStyle("-fx-text-fill:" + NEON_MID + ";");
        return l;
    }

    private Region sep() {
        Region r = new Region();
        r.setPrefSize(1, 12);
        r.setStyle("-fx-background-color:" + BORDER_COLOR + ";");
        HBox.setMargin(r, new Insets(0, 0, 0, 0));
        return r;
    }

    private void updateStatus() {
        statusGates.setText("GATES: " + gateNodes.size());
        statusWires.setText("WIRES: " + wires.size());
        statusMode.setText("MODE: " + currentMode.name());
    }

    //  SIDE RAIL
    private javafx.scene.control.ScrollPane buildIconRail() {
        VBox rail = new VBox(2);
        rail.setPrefWidth(RAIL_W - 16);
        rail.setMinWidth(RAIL_W - 16);
        rail.setPadding(new Insets(8, 4, 16, 4));
        rail.setAlignment(Pos.TOP_LEFT);
        rail.setFillWidth(true);

        rail.getChildren().add(sectionHeader("— TOOLS —", ACCENT_TOOLS));
        Label selectBtn = railBtn("⊹ SELECT  [S]",  ACCENT_TOOLS);
        Label wireBtn   = railBtn("⌇ WIRE    [W]",  ACCENT_TOOLS);
        Label deleteBtn = railBtn("✕ DELETE  [D]",  ACCENT_TOOLS);
        selectBtn.setOnMouseClicked(e -> setMode(ToolMode.SELECT));
        wireBtn.setOnMouseClicked(e   -> setMode(ToolMode.WIRE));
        deleteBtn.setOnMouseClicked(e -> setMode(ToolMode.DELETE));
        toolButtons.put(ToolMode.SELECT, selectBtn);
        toolButtons.put(ToolMode.WIRE,   wireBtn);
        toolButtons.put(ToolMode.DELETE, deleteBtn);
        rail.getChildren().addAll(selectBtn, wireBtn, deleteBtn);

        rail.getChildren().add(railDivider());
        rail.getChildren().add(sectionHeader("— GATES —", ACCENT_GATES));
        String[][] gates = {
            {"▷ INPUT",  "INPUT"},
            {"◁ OUTPUT", "OUTPUT"},
            {"⊓ AND",    "AND"},
            {"⊔ OR",     "OR"},
            {"◯ NOT",    "NOT"},
            {"⊕ XOR",    "XOR"},
            {"⊼ NAND",   "NAND"},
            {"⊽ NOR",    "NOR"}
        };
        for (String[] g : gates) {
            Label btn = railBtn(g[0], ACCENT_GATES);
            String type = g[1];
            btn.setOnMouseClicked(e -> addGate(type));
            rail.getChildren().add(btn);
        }

        rail.getChildren().add(railDivider());
        rail.getChildren().add(sectionHeader("— GENERATE —", ACCENT_GEN));
        Label genV  = railBtn("◈ VERILOG",   ACCENT_GEN);
        Label genT  = railBtn("◉ TESTBENCH", ACCENT_GEN);
        Label genTT = railBtn("⊞ TRUTH TBL", ACCENT_GEN);
        genV.setOnMouseClicked(e  -> showFloatingPanel("VERILOG",
                VerilogGenerator.generate(logicalGates)));
        genT.setOnMouseClicked(e  -> showFloatingPanel("TESTBENCH",
                TestbenchGenerator.generate(logicalGates)));
        genTT.setOnMouseClicked(e -> showFloatingPanel("TRUTH TABLE",
                TruthTableGenerator.generate(logicalGates)));
        rail.getChildren().addAll(genV, genT, genTT);

        rail.getChildren().add(railDivider());
        rail.getChildren().add(sectionHeader("— ANALYSIS —", ACCENT_ANAL));
        Label waveBtn = railBtn("∿ WAVEFORM", ACCENT_ANAL);
        Label kmapBtn = railBtn("⊠ K-MAP",    ACCENT_ANAL);
        waveBtn.setOnMouseClicked(e -> showWaveformPanel());
        kmapBtn.setOnMouseClicked(e -> showKMapPanel());
        rail.getChildren().addAll(waveBtn, kmapBtn);

        rail.getChildren().add(railDivider());
        rail.getChildren().add(sectionHeader("— EDIT —", NEON_WHITE));
        Label undoBtn = railBtn("↩ UNDO",      NEON_WHITE);
        Label redoBtn = railBtn("↪ REDO",      NEON_WHITE);
        Label clrBtn  = railBtn("⌫ CLEAR ALL", "#ff6666");
        undoBtn.setOnMouseClicked(e -> undo());
        redoBtn.setOnMouseClicked(e -> redo());
        clrBtn.setOnMouseClicked(e  -> clearAll());
        rail.getChildren().addAll(undoBtn, redoBtn, clrBtn);

        highlightRailBtn(selectBtn);

        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(rail);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPrefWidth(RAIL_W);
        scroll.setMinWidth(RAIL_W);
        scroll.setMaxWidth(RAIL_W);
        scroll.setStyle(
            "-fx-background-color:" + BG_PANEL + ";" +
            "-fx-background:" + BG_PANEL + ";" +
            "-fx-border-color:" + BORDER_COLOR + ";-fx-border-width:0 1 0 0;" +
            "-fx-padding:0;"
        );
        return scroll;
    }

    private Label railBtn(String text, String accentColor) {
        Label btn = new Label(text);
        btn.setFont(Font.font("Monospace", FontWeight.BOLD, 12));
        btn.setAlignment(Pos.CENTER_LEFT);
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setPrefHeight(32);
        btn.setMinHeight(32);
        btn.setPadding(new Insets(0, 6, 0, 12));
        btn.setCursor(Cursor.HAND);
        btn.setStyle(styleRailDim());
        btn.setWrapText(false);
        VBox.setMargin(btn, new Insets(1, 4, 1, 4));

        btn.setOnMouseEntered(e -> {
            if (btn != activeRailBtn)
                btn.setStyle(styleRailHover(accentColor));
        });
        btn.setOnMouseExited(e -> {
            if (btn != activeRailBtn)
                btn.setStyle(styleRailDim());
        });
        return btn;
    }

    private Label sectionHeader(String text, String color) {
        Label l = new Label(text);
        l.setFont(Font.font("Monospace", FontWeight.BOLD, 9));
        l.setStyle("-fx-text-fill:" + color + ";-fx-padding:10 0 4 0;");
        l.setAlignment(Pos.CENTER);
        l.setMaxWidth(Double.MAX_VALUE);
        VBox.setMargin(l, new Insets(0, 4, 0, 4));
        return l;
    }

    private void highlightRailBtn(Label btn) {
        if (activeRailBtn != null) activeRailBtn.setStyle(styleRailDim());
        activeRailBtn = btn;
        if (btn != null) btn.setStyle(styleRailActive());
    }

    private String styleRailDim() {
        return "-fx-text-fill:#888888;" +
               "-fx-background-color:transparent;" +
               "-fx-background-radius:4;-fx-border-color:transparent;-fx-border-radius:4;";
    }
    private String styleRailHover(String accent) {
        return "-fx-text-fill:" + accent + ";" +
               "-fx-background-color:#181818;" +
               "-fx-background-radius:4;-fx-border-color:#2a2a2a;-fx-border-radius:4;";
    }
    private String styleRailActive() {
        return "-fx-text-fill:" + NEON_WHITE + ";" +
               "-fx-background-color:#1a1a1a;" +
               "-fx-background-radius:4;" +
               "-fx-border-color:#444444;-fx-border-width:1;-fx-border-radius:4;";
    }

    private Region railDivider() {
        Region r = new Region();
        r.setPrefHeight(1);
        r.setPrefWidth(RAIL_W - 20);
        r.setStyle("-fx-background-color:" + BORDER_COLOR + ";");
        VBox.setMargin(r, new Insets(4, 5, 4, 5));
        return r;
    }

    //  UNDO / REDO
    private CircuitSnapshot captureSnapshot() {
        List<String[]> gateData = new ArrayList<>();
        for (GateNode gn : gateNodes) {
            gateData.add(new String[]{
                gn.getLogic().getType(),
                gn.getLogic().getName(),
                String.valueOf(gn.getLayoutX()),
                String.valueOf(gn.getLayoutY()),
                String.valueOf(gn.getLogic().getValue())
            });
        }
        List<String[]> connData = new ArrayList<>();
        for (WireConnection w : wires) {
            if (w.getSource() != null && w.getTarget() != null)
                connData.add(new String[]{ w.getSource().getName(), w.getTarget().getName() });
        }
        return new CircuitSnapshot(gateData, connData);
    }

    private void pushSnapshot() {
        if (suppressSnapshot) return;
        undoStack.add(captureSnapshot());
        if (undoStack.size() > MAX_HISTORY) undoStack.remove(0);
        redoStack.clear();
    }

    private void undo() {
        if (undoStack.isEmpty()) return;
        redoStack.add(captureSnapshot());
        CircuitSnapshot snap = undoStack.remove(undoStack.size() - 1);
        restoreSnapshot(snap);
    }

    private void redo() {
        if (redoStack.isEmpty()) return;
        undoStack.add(captureSnapshot());
        CircuitSnapshot snap = redoStack.remove(redoStack.size() - 1);
        restoreSnapshot(snap);
    }

    private void restoreSnapshot(CircuitSnapshot snap) {
        suppressSnapshot = true;

        clearAllSilent();

        Map<String, GateNode> byName = new HashMap<>();
        for (String[] d : snap.gates) {
            String type = d[0], name = d[1];
            double lx = Double.parseDouble(d[2]), ly = Double.parseDouble(d[3]);
            boolean val = Boolean.parseBoolean(d[4]);

            GateNode gn = GateNode.createProgrammatic(type, name);
            if (gn == null) continue;
            gn.setLayoutX(lx);
            gn.setLayoutY(ly);
            gn.getLogic().setValue(val);
            attachGateHandlers(gn);
            drawingLayer.getChildren().add(gn);
            allPins.addAll(gn.getPins());
            logicalGates.add(gn.getLogic());
            gateNodes.add(gn);
            byName.put(name, gn);
        }

        for (String[] conn : snap.connections) {
            String srcName = conn[0], tgtName = conn[1];
            GateNode src = byName.get(srcName);
            GateNode tgt = byName.get(tgtName);
            if (src == null || tgt == null) continue;

            Circle srcPin = src.getPins().stream()
                    .filter(p -> src.getPinType(p) == PinType.OUTPUT)
                    .findFirst().orElse(null);
            Circle tgtPin = tgt.getPins().stream()
                    .filter(p -> tgt.getPinType(p) == PinType.INPUT)
                    .findFirst().orElse(null);
            if (srcPin == null || tgtPin == null) continue;

            WireConnection wire = new WireConnection(drawingLayer, srcPin, tgtPin);
            if (wire.isValid()) wires.add(wire);
        }

        simulate();
        updateStatus();
        suppressSnapshot = false;
    }

    //  GATE ADDING / CLEARING
    private void addGate(String type) {
        pushSnapshot();
        GateNode gate = GateNode.create(type);
        if (gate == null) return;
        int count = gateNodes.size();
        gate.setLayoutX(150 + (count % 8) * 80);
        gate.setLayoutY(150 + (count % 5) * 70);
        attachGateHandlers(gate);
        drawingLayer.getChildren().add(gate);
        allPins.addAll(gate.getPins());
        logicalGates.add(gate.getLogic());
        gateNodes.add(gate);
        recordWaveformSnapshot();
        updateStatus();
    }

    private void attachGateHandlers(GateNode gate) {
        gate.attachDeleteMenu(() -> {
            pushSnapshot();
            removeGate(gate, null);
            updateStatus();
        });
    }

    private void clearAll() {
        pushSnapshot();
        clearAllSilent();
        updateStatus();
    }

    private void clearAllSilent() {
        for (WireConnection w : wires) w.remove();
        wires.clear();
        for (GateNode gn : gateNodes) drawingLayer.getChildren().remove(gn);
        gateNodes.clear();
        logicalGates.clear();
        allPins.clear();
        waveformHistory.clear();
        waveformLabels.clear();
    }

    //  SIMULATION
    private void simulate() {
        for (LogicalGate g : logicalGates) g.evaluate();
        for (WireConnection w : wires)     w.updateColor();
        recordWaveformSnapshot();
    }

    private void recordWaveformSnapshot() {
        List<LogicalGate> signals = new ArrayList<>();
        logicalGates.stream().filter(g -> g.getType().equals("INPUT")).forEach(signals::add);
        logicalGates.stream().filter(g -> g.getType().equals("OUTPUT")).forEach(signals::add);
        if (signals.isEmpty()) return;

        boolean[] snapshot = new boolean[signals.size()];
        for (int i = 0; i < signals.size(); i++) snapshot[i] = signals.get(i).getValue();
        waveformHistory.add(snapshot);
        if (waveformHistory.size() > MAX_SNAPSHOTS) waveformHistory.remove(0);

        waveformLabels.clear();
        for (LogicalGate g : signals) waveformLabels.add(g.getName());
    }

    //  MODE
    private void setMode(ToolMode mode) {
        currentMode = mode;
        if (startPin != null) { startPin.setFill(Color.WHITE); startPin.setRadius(5); startPin = null; }
        toolIndicator.setText("●  " + mode.name());
        highlightRailBtn(toolButtons.get(mode));
        updateStatus();
    }

    //  GRID & PIN HELPERS
    private Circle findNearbyPin(double x, double y) {
        for (Circle pin : allPins) {
            double px = pin.getParent().getLayoutX() + pin.getLayoutX();
            double py = pin.getParent().getLayoutY() + pin.getLayoutY();
            if (Math.hypot(px - x, py - y) < SNAP_RADIUS) return pin;
        }
        return null;
    }

    private void drawGrid(Canvas canvas) {
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.setFill(Color.web(BG_DARK));
        gc.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        double pulse = 0.12 + 0.05 * Math.sin(pulsePhase);
        gc.setFill(Color.color(pulse, pulse, pulse));
        for (int x = GRID_SIZE; x < canvas.getWidth();  x += GRID_SIZE)
            for (int y = GRID_SIZE; y < canvas.getHeight(); y += GRID_SIZE)
                gc.fillOval(x - 1, y - 1, 2, 2);
    }

    //  FLOATING PANELS (unchanged structure, improved styling)
    private void showFloatingPanel(String title, String content) {
        TextArea area = new TextArea(content);
        area.setEditable(false);
        area.setFont(Font.font("Monospace", 11));
        area.setStyle("-fx-control-inner-background:#080808;-fx-text-fill:white;-fx-border-color:transparent;");
        VBox.setVgrow(area, Priority.ALWAYS);
        showFloatingPanelWithNode(title, area, 440, 310);
    }

    private void showFloatingPanelWithNode(String title, javafx.scene.Node node, int width, int height) {
        VBox panel = new VBox(0);
        panel.setStyle(
            "-fx-background-color:#0c0c0c;" +
            "-fx-border-color:#2e2e2e;-fx-border-width:1;" +
            "-fx-border-radius:8;-fx-background-radius:8;"
        );
        panel.setPrefWidth(width);
        panel.setPrefHeight(height);

        HBox titleBar = new HBox(8);
        titleBar.setPadding(new Insets(8, 12, 8, 14));
        titleBar.setAlignment(Pos.CENTER_LEFT);
        titleBar.setStyle(
            "-fx-background-color:#111111;" +
            "-fx-background-radius:8 8 0 0;" +
            "-fx-border-color:#2a2a2a;-fx-border-width:0 0 1 0;"
        );

        String dotColor = title.equals("VERILOG") ? ACCENT_GEN
                        : title.equals("TESTBENCH") ? ACCENT_GEN
                        : title.equals("TRUTH TABLE") ? ACCENT_GEN
                        : title.equals("WAVEFORM") ? ACCENT_ANAL
                        : title.equals("K-MAP") ? ACCENT_ANAL
                        : NEON_WHITE;

        Label dot = new Label("◈");
        dot.setStyle("-fx-text-fill:" + dotColor + ";");
        dot.setFont(Font.font("Monospace", 11));

        Label titleLbl = new Label(title);
        titleLbl.setFont(Font.font("Monospace", FontWeight.BOLD, 11));
        titleLbl.setStyle("-fx-text-fill:white;");

        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);

        Label closeBtn = new Label("✕");
        closeBtn.setFont(Font.font("Monospace", 12));
        closeBtn.setStyle("-fx-text-fill:#444;-fx-cursor:hand;");
        closeBtn.setOnMouseEntered(e -> closeBtn.setStyle("-fx-text-fill:white;-fx-cursor:hand;"));
        closeBtn.setOnMouseExited(e  -> closeBtn.setStyle("-fx-text-fill:#444;-fx-cursor:hand;"));
        closeBtn.setOnMouseClicked(e -> floatingLayer.getChildren().remove(panel));

        titleBar.getChildren().addAll(dot, titleLbl, sp, closeBtn);

        VBox.setVgrow(node, Priority.ALWAYS);
        panel.getChildren().addAll(titleBar, node);

        double offset = floatingLayer.getChildren().size() * 30.0;
        panel.setLayoutX(90 + offset);
        panel.setLayoutY(55 + offset);

        final double[] drag = new double[2];
        titleBar.setOnMousePressed(e -> {
            drag[0] = e.getSceneX() - panel.getLayoutX();
            drag[1] = e.getSceneY() - panel.getLayoutY();
        });
        titleBar.setOnMouseDragged(e -> {
            panel.setLayoutX(e.getSceneX() - drag[0]);
            panel.setLayoutY(e.getSceneY() - drag[1]);
        });

        panel.setOpacity(0);
        floatingLayer.getChildren().add(panel);
        FadeTransition ft = new FadeTransition(Duration.millis(180), panel);
        ft.setFromValue(0); ft.setToValue(1); ft.play();
    }

    //  WAVEFORM PANEL
    private void showWaveformPanel() {
        if (waveformHistory.isEmpty() || waveformLabels.isEmpty()) {
            showFloatingPanel("WAVEFORM", "No simulation data yet.\nToggle some INPUT gates first.");
            return;
        }
        int    numSignals = waveformLabels.size();
        int    numSteps   = waveformHistory.size();
        double rowH   = 50, labelW = 68, stepW = 18, padTop = 10;
        double canvasW = labelW + stepW * numSteps + 20;
        double canvasH = padTop + rowH * numSignals + 20;

        Canvas waveCanvas = new Canvas(canvasW, canvasH);
        GraphicsContext gc = waveCanvas.getGraphicsContext2D();
        gc.setFill(Color.web("#080808"));
        gc.fillRect(0, 0, canvasW, canvasH);

        Color[] sigColors = {Color.WHITE, Color.CYAN, Color.LIME, Color.ORANGE, Color.VIOLET, Color.YELLOW};

        for (int s = 0; s < numSignals; s++) {
            double y     = padTop + s * rowH;
            Color  color = sigColors[s % sigColors.length];
            gc.setFill(color);
            gc.setFont(Font.font("Monospace", 11));
            gc.fillText(waveformLabels.get(s), 4, y + rowH * 0.6);
            gc.setStroke(color); gc.setLineWidth(1.5);
            double high = y + rowH * 0.15, low = y + rowH * 0.75;
            for (int t = 0; t < numSteps; t++) {
                if (s >= waveformHistory.get(t).length) continue;
                boolean val = waveformHistory.get(t)[s];
                double curY = val ? high : low;
                double x1 = labelW + t * stepW, x2 = labelW + (t + 1) * stepW;
                if (t > 0 && s < waveformHistory.get(t-1).length) {
                    boolean pv = waveformHistory.get(t-1)[s];
                    if (pv != val) gc.strokeLine(x1, val ? low : high, x1, curY);
                }
                gc.strokeLine(x1, curY, x2, curY);
            }
            gc.setStroke(Color.color(0.15, 0.15, 0.15)); gc.setLineWidth(0.5);
            gc.strokeLine(0, y + rowH - 4, canvasW, y + rowH - 4);
        }
        gc.setFill(Color.color(0.4, 0.4, 0.4));
        gc.setFont(Font.font("Monospace", 9));
        for (int t = 0; t < numSteps; t += 5)
            gc.fillText(String.valueOf(t), labelW + t * stepW, canvasH - 4);

        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(waveCanvas);
        scroll.setFitToHeight(true);
        scroll.setStyle("-fx-background-color:#080808;-fx-background:#080808;");
        scroll.setPrefSize(560, Math.min(canvasH + 20, 350));
        showFloatingPanelWithNode("WAVEFORM", scroll, 560, Math.min((int) canvasH + 60, 400));
    }

    //  K-MAP PANEL
    private void showKMapPanel() {
        KMapGenerator.KMapResult result = KMapGenerator.generate(logicalGates);
        if (result == null) {
            showFloatingPanel("K-MAP",
                logicalGates.stream().noneMatch(g -> g.getType().equals("INPUT"))
                    ? "No gates in circuit."
                    : "K-Map supports 2–4 input variables only.");
            return;
        }
        int n = result.numVars;
        int[] rowOrder, colOrder;
        String[] rowLabels, colLabels;
        List<String> names = result.inputNames;

        if (n == 2) {
            rowOrder = new int[]{0,1}; colOrder = new int[]{0,1};
            rowLabels = new String[]{"0","1"}; colLabels = new String[]{"0","1"};
        } else if (n == 3) {
            rowOrder = new int[]{0,1}; colOrder = new int[]{0,1,3,2};
            rowLabels = new String[]{"0","1"}; colLabels = new String[]{"00","01","11","10"};
        } else {
            rowOrder = new int[]{0,1,3,2}; colOrder = new int[]{0,1,3,2};
            rowLabels = new String[]{"00","01","11","10"}; colLabels = new String[]{"00","01","11","10"};
        }

        int rows = rowOrder.length, cols = colOrder.length;
        double cellSize = 52, headerW = 50, headerH = 36;
        double canvasW = headerW + cols * cellSize + 20;
        double canvasH = headerH + rows * cellSize + 80;

        Canvas kmapCanvas = new Canvas(canvasW, canvasH);
        GraphicsContext gc = kmapCanvas.getGraphicsContext2D();
        gc.setFill(Color.web("#080808")); gc.fillRect(0, 0, canvasW, canvasH);

        Color[] groupColors  = {Color.color(0.2,0.6,1.0,0.3), Color.color(1.0,0.3,0.3,0.3),
                                Color.color(0.2,0.9,0.2,0.3), Color.color(1.0,0.8,0.0,0.3),
                                Color.color(0.8,0.2,0.8,0.3), Color.color(0.0,0.9,0.9,0.3)};
        Color[] groupBorders = {Color.color(0.2,0.6,1.0,0.9), Color.color(1.0,0.3,0.3,0.9),
                                Color.color(0.2,0.9,0.2,0.9), Color.color(1.0,0.8,0.0,0.9),
                                Color.color(0.8,0.2,0.8,0.9), Color.color(0.0,0.9,0.9,0.9)};

        for (KMapGenerator.Group group : result.groups) {
            int ci = group.colorIndex % groupColors.length;
            gc.setFill(groupColors[ci]); gc.setStroke(groupBorders[ci]); gc.setLineWidth(2);
            for (int cell : group.cells) {
                int ri = -1, ci2 = -1;
                for (int r = 0; r < rows; r++)
                    for (int c = 0; c < cols; c++)
                        if (getMintermIndex(n, rowOrder[r], colOrder[c]) == cell) { ri = r; ci2 = c; }
                if (ri < 0) continue;
                double rx = headerW + ci2 * cellSize + 3, ry = headerH + ri * cellSize + 3;
                gc.fillRoundRect(rx, ry, cellSize-6, cellSize-6, 8, 8);
                gc.strokeRoundRect(rx, ry, cellSize-6, cellSize-6, 8, 8);
            }
        }
        gc.setFill(Color.color(0.5,0.5,0.5)); gc.setFont(Font.font("Monospace", 10));
        String colAxisLabel = n==2 ? names.get(1) : n==3 ? names.get(1)+names.get(2) : names.get(2)+names.get(3);
        gc.fillText(colAxisLabel, headerW + cols*cellSize/2-10, 14);
        for (int c = 0; c < cols; c++) {
            gc.setFill(Color.color(0.6,0.6,0.6));
            gc.fillText(colLabels[c], headerW+c*cellSize+cellSize/2-8, headerH-6);
        }
        gc.setFill(Color.color(0.5,0.5,0.5));
        gc.fillText(n>=2?names.get(0):"", 4, headerH+rows*cellSize/2);
        for (int r = 0; r < rows; r++) {
            gc.setFill(Color.color(0.6,0.6,0.6));
            gc.fillText(rowLabels[r], headerW-22, headerH+r*cellSize+cellSize/2+4);
        }
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double cx = headerW+c*cellSize, cy = headerH+r*cellSize;
                gc.setStroke(Color.color(0.25,0.25,0.25)); gc.setLineWidth(1);
                gc.strokeRect(cx, cy, cellSize, cellSize);
                int mIdx = getMintermIndex(n, rowOrder[r], colOrder[c]);
                int val  = result.minterms[mIdx];
                gc.setFill(val==1 ? Color.WHITE : Color.color(0.4,0.4,0.4));
                gc.setFont(Font.font("Monospace", FontWeight.BOLD, 16));
                gc.fillText(String.valueOf(val), cx+cellSize/2-5, cy+cellSize/2+6);
                gc.setFill(Color.color(0.35,0.35,0.35)); gc.setFont(Font.font("Monospace", 9));
                gc.fillText(String.valueOf(mIdx), cx+3, cy+11);
            }
        }
        gc.setFill(Color.WHITE);
        gc.setFont(Font.font("Monospace", FontWeight.BOLD, 13));
        gc.fillText(result.equation, headerW, headerH+rows*cellSize+30);
        gc.setFont(Font.font("Monospace", 10));
        double legendX = headerW, legendY = headerH+rows*cellSize+50;
        for (int i = 0; i < result.groups.size(); i++) {
            int ci = result.groups.get(i).colorIndex % groupBorders.length;
            gc.setFill(groupBorders[ci]); gc.fillRect(legendX, legendY-8, 12, 10);
            gc.setFill(Color.color(0.7,0.7,0.7));
            gc.fillText(result.groups.get(i).term, legendX+16, legendY);
            legendX += 60;
            if (legendX > canvasW-60) { legendX = headerW; legendY += 18; }
        }
        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(kmapCanvas);
        scroll.setStyle("-fx-background-color:#080808;-fx-background:#080808;");
        scroll.setPrefSize(Math.min((int)canvasW+20,560), Math.min((int)canvasH+20,450));
        showFloatingPanelWithNode("K-MAP", scroll,
                Math.min((int)canvasW+40,580), Math.min((int)canvasH+80,500));
    }

    private int getMintermIndex(int n, int rowBits, int colBits) {
        if (n == 2) return (rowBits << 1) | colBits;
        if (n == 3) return (rowBits << 2) | colBits;
        return (rowBits << 2) | colBits;
    }

    //  INTRO ANIMATION
    private void playIntro(StackPane root) {
        double W = 1100, H = 720;
        Pane overlay = new Pane();
        overlay.setStyle("-fx-background-color:#000000;");
        overlay.setPrefSize(W, H);
        Canvas ic = new Canvas(W, H);
        GraphicsContext gc = ic.getGraphicsContext2D();

        Line scan = new Line(0, 0, W, 0);
        scan.setStroke(Color.WHITE); scan.setStrokeWidth(2); scan.setOpacity(0);
        DropShadow sg = new DropShadow(20, Color.WHITE); sg.setInput(new Glow(0.8));
        scan.setEffect(sg);

        Text hex = new Text("⬡");
        hex.setFont(Font.font("Monospace", FontWeight.BOLD, 72));
        hex.setFill(Color.WHITE); hex.setOpacity(0);
        DropShadow hg = new DropShadow(30, Color.WHITE); hg.setInput(new Glow(0.9));
        hex.setEffect(hg); hex.setLayoutX(W/2-40); hex.setLayoutY(H/2-30);

        Text ttx = new Text("");
        ttx.setFont(Font.font("Monospace", FontWeight.BOLD, 36));
        ttx.setFill(Color.WHITE);
        DropShadow tg = new DropShadow(20, Color.WHITE); tg.setInput(new Glow(0.7));
        ttx.setEffect(tg); ttx.setLayoutX(W/2-200); ttx.setLayoutY(H/2+60);

        Text sub = new Text("DIGITAL DESIGN WORKBENCH  v2.0");
        sub.setFont(Font.font("Monospace", FontWeight.NORMAL, 14));
        sub.setFill(Color.color(0.55,0.55,0.55)); sub.setOpacity(0);
        sub.setLayoutX(W/2-160); sub.setLayoutY(H/2+90);

        VBox boot = new VBox(4);
        boot.setLayoutX(W/2-160); boot.setLayoutY(H/2+115); boot.setOpacity(0);
        for (String ln : new String[]{
                "> INITIALIZING LOGIC ENGINE...",
                "> LOADING GATE LIBRARY...",
                "> LOADING UNDO ENGINE...",
                "> SYSTEM READY"}) {
            Label l = new Label(ln);
            l.setFont(Font.font("Monospace", 12));
            l.setStyle("-fx-text-fill:#777777;");
            boot.getChildren().add(l);
        }

        Rectangle flash = new Rectangle(W, H, Color.WHITE); flash.setOpacity(0);
        overlay.getChildren().addAll(ic, scan, hex, ttx, sub, boot, flash);
        root.getChildren().add(overlay);

        boolean[] done = {false}; long[] t0 = {0};
        AnimationTimer gb = new AnimationTimer() {
            @Override public void handle(long now) {
                if (t0[0]==0) t0[0]=now;
                double prog = Math.min((now-t0[0])/1e9/0.7, 1.0);
                gc.setFill(Color.BLACK); gc.fillRect(0,0,W,H);
                gc.setFill(Color.color(0.18,0.18,0.18));
                for (int x=GRID_SIZE;x<W;x+=GRID_SIZE)
                    for (int y=GRID_SIZE;y<H*prog;y+=GRID_SIZE)
                        gc.fillOval(x-1,y-1,2,2);
                scan.setOpacity(prog<1.0?0.9:0);
                scan.setStartY(H*prog); scan.setEndY(H*prog);
                if (prog>=1.0 && !done[0]) { done[0]=true; stop(); }
            }
        };

        PauseTransition p1 = new PauseTransition(Duration.seconds(0.4));
        PauseTransition gd = new PauseTransition(Duration.seconds(0.75));
        gd.setOnFinished(e -> gb.start());
        PauseTransition p2 = new PauseTransition(Duration.seconds(1.2));
        p2.setOnFinished(e -> new Timeline(
            new KeyFrame(Duration.ZERO,        k -> hex.setOpacity(0.3)),
            new KeyFrame(Duration.millis(200), k -> hex.setOpacity(1.0)),
            new KeyFrame(Duration.millis(400), k -> hex.setOpacity(0.5)),
            new KeyFrame(Duration.millis(600), k -> hex.setOpacity(1.0))
        ).play());
        String ft = "LUMINA-JARVIS";
        Timeline tw = new Timeline();
        for (int i=0;i<=ft.length();i++) {
            final String p = ft.substring(0,i);
            tw.getKeyFrames().add(new KeyFrame(Duration.millis(1900+i*80), ev -> ttx.setText(p)));
        }
        PauseTransition p3 = new PauseTransition(Duration.seconds(3.0));
        p3.setOnFinished(e -> { FadeTransition f=new FadeTransition(Duration.millis(400),sub);
            f.setFromValue(0); f.setToValue(1); f.play(); });
        PauseTransition p4 = new PauseTransition(Duration.seconds(3.4));
        p4.setOnFinished(e -> {
            boot.setOpacity(1);
            for (int i=0;i<boot.getChildren().size();i++) {
                final int idx=i; boot.getChildren().get(i).setOpacity(0);
                new Timeline(new KeyFrame(Duration.millis(i*300), ev -> {
                    boot.getChildren().get(idx).setOpacity(1);
                    if (idx==boot.getChildren().size()-1)
                        ((Label)boot.getChildren().get(idx)).setStyle("-fx-text-fill:white;");
                })).play();
            }
        });
        PauseTransition p5 = new PauseTransition(Duration.seconds(4.5));
        p5.setOnFinished(e -> {
            Timeline flashAnim = new Timeline(
                new KeyFrame(Duration.ZERO,        k -> flash.setOpacity(0)),
                new KeyFrame(Duration.millis(80),  k -> flash.setOpacity(0.85)),
                new KeyFrame(Duration.millis(200), k -> flash.setOpacity(0))
            );
            flashAnim.setOnFinished(ev -> root.getChildren().remove(overlay));
            flashAnim.play();
        });
        new SequentialTransition(p1, gd).play();
        tw.play(); p2.play(); p3.play(); p4.play(); p5.play();
    }

    public static void main(String[] args) { launch(); }
}