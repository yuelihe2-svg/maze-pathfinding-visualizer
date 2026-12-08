package edu.nyu.cs6103.maze.persistence;

import edu.nyu.cs6103.maze.model.Cell;
import edu.nyu.cs6103.maze.model.GenerationSettings;
import edu.nyu.cs6103.maze.model.GridSnapshot;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Versioned, bounded binary data; never Java object serialization. Walls retain their terrain. */
final class SnapshotCodec {
    static final int VERSION = 1;
    record Decoded(GridSnapshot snapshot, String generatorVersion) { }
    private SnapshotCodec() { }

    static byte[] encode(GridSnapshot map) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(VERSION);
            out.writeInt(map.rows()); out.writeInt(map.columns());
            writeCell(out, map.start()); writeCell(out, map.goal());
            for (int row = 0; row < map.rows(); row++) {
                for (int column = 0; column < map.columns(); column++) {
                    Cell cell = new Cell(row, column);
                    out.writeBoolean(map.isWall(cell));
                    out.writeByte(map.terrainCost(cell));
                }
            }
            out.writeBoolean(map.generationSettings().isPresent());
            if (map.generationSettings().isPresent()) {
                GenerationSettings settings = map.generationSettings().orElseThrow();
                out.writeLong(settings.seed());
                out.writeDouble(settings.extraPassageProbability());
                out.writeBoolean(settings.weightedTerrain());
                out.writeUTF(GenerationSettings.IMPLEMENTATION_VERSION);
            }
        }
        return bytes.toByteArray();
    }

    static Decoded decode(byte[] bytes) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != VERSION) { throw new IOException("Unsupported snapshot encoding"); }
            int rows = in.readInt(), columns = in.readInt();
            if (rows < 1 || rows > 51 || columns < 1 || columns > 51) {
                throw new IOException("Invalid stored grid dimensions");
            }
            Cell start = readCell(in), goal = readCell(in);
            boolean[][] walls = new boolean[rows][columns];
            int[][] costs = new int[rows][columns];
            for (int row = 0; row < rows; row++) {
                for (int column = 0; column < columns; column++) {
                    walls[row][column] = in.readBoolean();
                    costs[row][column] = in.readUnsignedByte();
                }
            }
            GenerationSettings settings = null;
            String generatorVersion = null;
            if (in.readBoolean()) {
                settings = new GenerationSettings(rows, columns, in.readLong(), in.readDouble(), in.readBoolean());
                generatorVersion = in.readUTF();
                if (generatorVersion.isBlank()) { throw new IOException("Missing generator version"); }
            }
            if (in.available() != 0) { throw new IOException("Unexpected snapshot data"); }
            return new Decoded(new GridSnapshot(walls, costs, start, goal, settings), generatorVersion);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid stored snapshot", invalid);
        }
    }

    static byte[] encodePath(List<Cell> path) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(path.size());
            for (Cell cell : path) { writeCell(out, cell); }
        }
        return bytes.toByteArray();
    }

    static List<Cell> decodePath(byte[] bytes) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int size = in.readInt();
            if (size < 0 || size > 51 * 51 || in.available() != size * 8) {
                throw new IOException("Invalid stored path length");
            }
            List<Cell> path = new ArrayList<>(size);
            for (int index = 0; index < size; index++) { path.add(readCell(in)); }
            return List.copyOf(path);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid stored path", invalid);
        }
    }

    private static void writeCell(DataOutputStream out, Cell cell) throws IOException {
        out.writeInt(cell.row()); out.writeInt(cell.column());
    }

    private static Cell readCell(DataInputStream in) throws IOException { return new Cell(in.readInt(), in.readInt()); }
}
