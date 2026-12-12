package com.thesis.transfer.ui;

import com.thesis.transfer.model.ChunkRecord;
import com.thesis.transfer.model.ChunkStatus;
import java.util.List;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;

/** One cell per chunk (grouped for very large files), coloured by the least advanced state in the cell. */
class ChunkMap extends Pane {

    private static final double CELL = 10;
    private final Canvas canvas = new Canvas();
    private List<ChunkRecord> chunks = List.of();

    ChunkMap() {
        getChildren().add(canvas);
        setMinHeight(72);
        setPrefHeight(72);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        canvas.widthProperty().addListener(o -> draw());
        canvas.heightProperty().addListener(o -> draw());
    }

    void show(List<ChunkRecord> records) {
        chunks = records;
        draw();
    }

private void draw() {
    GraphicsContext g = canvas.getGraphicsContext2D();
    double w = canvas.getWidth(), h = canvas.getHeight();
    g.clearRect(0, 0, w, h);
    if (chunks.isEmpty() || w <= 0) return;
    int cells = (int) Math.min(chunks.size(), Math.max(1, w / 4));
    double cellWidth = w / cells;
    for (int c = 0; c < cells; c++) {
        int from = (int) ((long) c * chunks.size() / cells);
        int to = (int) ((long) (c + 1) * chunks.size() / cells);
        ChunkStatus worst = ChunkStatus.VERIFIED;
        for (int j = from; j < to; j++) {
            if (rank(chunks.get(j).status()) > rank(worst)) worst = chunks.get(j).status();
        }
        g.setFill(color(worst));
        g.fillRect(c * cellWidth, 0, Math.max(1, cellWidth - 2), h);
    }
}

    private static int rank(ChunkStatus s) {
        return switch (s) { case VERIFIED -> 0; case PENDING -> 1; case IN_PROGRESS -> 2; case FAILED -> 3; case INVALID -> 4; };
    }

    private static Color color(ChunkStatus s) {
        return Color.web(switch (s) {
            case VERIFIED -> "#0f8911";
            case PENDING -> "#c3ccd5";
            case IN_PROGRESS -> "#d99a1e";
            case FAILED -> "#c4574b";
            case INVALID -> "#8e2547";
        });
    }
}
