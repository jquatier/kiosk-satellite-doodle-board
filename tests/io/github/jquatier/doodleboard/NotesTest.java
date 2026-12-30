// SPDX-License-Identifier: Apache-2.0
package io.github.jquatier.doodleboard;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** Run with -ea. */
public final class NotesTest {
    public static void main(String[] args) throws Exception {
        Notes memory = new Notes(null);
        final int[] changes = {0};
        memory.addListener(() -> changes[0]++);
        assert memory.ids().size() == 1 : "there is always a note";
        String first = memory.ids().get(0);
        assert memory.draw(first, 2, 1, new float[] {0.1f, 0.2f, 0.5f, 0.6f});
        assert memory.draw(first, 0, 0, new float[] {0.3f, 0.3f}) : "a tap is a dot";
        assert !memory.draw(first, 0, 0, new float[] {0.3f});
        assert !memory.draw("nope", 0, 0, new float[] {0, 0, 1, 1});
        assert memory.strokes(first).size() == 2;
        assert memory.strokes(first).get(1).points.length == 4;
        assert memory.revision(first) == 2;
        assert changes[0] == 2;
        assert !memory.strokes(first).get(0).id.equals(memory.strokes(first).get(1).id);
        assert memory.undo(first) && memory.strokes(first).size() == 1 && memory.revision(first) == 3;

        assert memory.unseen() && memory.latest().equals(first);
        memory.markSeen();
        assert !memory.unseen();
        memory.undo(first);
        assert !memory.unseen() : "only drawing is new";
        memory.draw(first, 0, 0, new float[] {0, 0, 1, 1});
        assert memory.unseen();
        long before = memory.revision(first);
        memory.clear(first);
        assert memory.strokes(first).isEmpty() && memory.ids().size() == 1 && memory.revision(first) == before + 1;
        memory.draw(first, 0, 0, new float[] {0, 0, 1, 1});
        String second = memory.add();
        assert memory.ids().size() == 2 && memory.ids().get(1).equals(second) : "new notes go last";
        assert second.compareTo(first) > 0 : "IDs sort by age";
        memory.delete(first);
        assert memory.ids().size() == 1 && memory.ids().get(0).equals(second);
        memory.draw(second, 1, 1, new float[] {0, 0, 1, 1});
        memory.delete(second);
        assert memory.ids().size() == 1 && memory.strokes(second).isEmpty() : "the last note is emptied, not removed";
        assert !memory.undo(second);
        for (int i = 0; i < Notes.MAX_NOTES + 5; i++) memory.add();
        assert memory.ids().size() == Notes.MAX_NOTES && memory.full();

        // Text form.
        long[] revision = new long[1];
        assert Notes.decode("something else\n1\n", revision) == null;
        List<Notes.Stroke> read = Notes.decode("doodle-board 1\n7\nabc 2 1 400,800,2000,2400\njunk\nabd 1 1 1,2,3\nabe x 1 1,2,3,4\nabf 1 1 99999999,-99999999,0,0\n", revision);
        assert revision[0] == 7 && read.size() == 2 : read.size();
        assert Math.abs(read.get(0).points[0] - 0.1f) < 1e-4 && read.get(0).pen == 2;
        assert read.get(1).points[0] == Notes.REACH + 1 && read.get(1).points[1] == -Notes.REACH : "points are kept near the page";

        // Storage.
        File directory = Files.createTempDirectory("doodle-board-test").toFile();
        Notes stored = new Notes(directory);
        String a = stored.ids().get(0);
        stored.draw(a, 3, 2, new float[] {-0.25f, 0.5f, 1.25f, 0.5f});
        String b = stored.add();
        stored.draw(b, 1, 0, new float[] {0.5f, 0.5f, 0.6f, 0.6f});
        stored.draw(b, 1, 0, new float[] {0.1f, 0.1f, 0.2f, 0.2f});
        stored.undo(b);
        String c = stored.add();
        stored.delete(c);
        stored.close();
        Files.write(new File(directory, "0000000000000ff.note").toPath(), "not a note".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(directory, "..evil.note").toPath(), "doodle-board 1\n1\n".getBytes(StandardCharsets.UTF_8));

        Notes again = new Notes(directory);
        assert again.unseen() && again.latest().equals(b) : "what is new survives a restart";
        again.markSeen();
        assert !again.unseen();
        assert again.ids().size() == 2 : again.ids();
        assert again.ids().get(0).equals(a) && again.ids().get(1).equals(b) : "order survives";
        Notes.Stroke line = again.strokes(a).get(0);
        assert line.pen == 3 && line.width == 2 && Math.abs(line.points[0] + 0.25f) < 1e-3 && Math.abs(line.points[2] - 1.25f) < 1e-3;
        assert again.strokes(b).size() == 1 && again.revision(b) == 3;
        again.delete(a);
        again.delete(b);
        again.close();
        Notes empty = new Notes(directory);
        assert empty.ids().size() == 1 && empty.strokes(empty.ids().get(0)).isEmpty();
        empty.close();
        for (File file : directory.listFiles()) file.delete();
        directory.delete();
        System.out.println("NotesTest passed");
    }
}
