package com.example.lsmovil.vision;

import com.example.lsmovil.TestAssets;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.PoseLibrary;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;

import org.junit.Assume;
import org.junit.Test;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Measures the matcher of words. For every word, the lowest score of people who imitate the model, of the original
 * recording, and of the other words: WORD_STUDY=scores.csv ./gradlew :app:testDebugUnitTest --tests '*WordStudyTest*'
 */
public class WordStudyTest {
    private static final int PEOPLE = 6;

    @Test
    public void study() throws Exception {
        String to = System.getenv("WORD_STUDY");
        Assume.assumeTrue("no study requested", to != null);
        PoseLibrary models = TestAssets.poses();
        PoseLibrary original = PoseLibrary.parse(Files.readAllBytes(Paths.get("../ml/grabadas.bin")), TestAssets.catalog());
        List<Sign> words = TestAssets.catalog().ofKind(SignKind.WORD);
        Map<String, String> rows = new TreeMap<>(words.parallelStream().collect(Collectors.toMap(w -> w.id, w -> {
            StringBuilder out = new StringBuilder();
            for (Sign other : words) {
                PoseClip a = models.clip(other.id), b = original.clip(other.id);
                boolean both = a.secondHand;
                for (int i = 0; i < PEOPLE; i++) {
                    // Other words only need a few people.
                    if (other == w || i < 2) {
                        out.append(w.id).append(',').append(other.id).append(",model,").append(Learner.lowest(models.clip(w.id), a, both, i)).append('\n');
                        out.append(w.id).append(',').append(other.id).append(",original,").append(Learner.lowest(models.clip(w.id), b, both, i)).append('\n');
                    }
                }
                if (other == w) {
                    out.append(w.id).append(',').append(other.id).append(",still,").append(Learner.still(models.clip(w.id), a, both)).append('\n');
                }
            }
            return out.toString();
        })));
        try (PrintWriter o = new PrintWriter(to)) {
            rows.values().forEach(o::print);
        }
    }

    /**
     * The same with what the detectors saw, one image per line: sign, time, face and then every hand after a bar, as
     * {@code W_yo 80 240 160 220 | false x y z x y z ...}. WORD_SCENES=scenes.txt WORD_STUDY=scores.csv.
     */
    @Test
    public void studyScenes() throws Exception {
        String from = System.getenv("WORD_SCENES"), to = System.getenv("WORD_STUDY");
        Assume.assumeTrue("no scenes", from != null && to != null);
        Map<String, List<Scene>> seen = new TreeMap<>();
        for (String line : Files.readAllLines(Paths.get(from))) {
            String[] part = line.split(" \\| "), head = part[0].split(" ");
            float[] face = {Float.parseFloat(head[2]), Float.parseFloat(head[3]), Float.parseFloat(head[4])};
            long time = Long.parseLong(head[1]);
            List<HandFrame> hands = new ArrayList<>();
            for (int i = 1; i < part.length; i++) {
                String[] n = part[i].split(" ");
                float[] p = new float[VisionConfig.LANDMARKS * 3];
                for (int k = 0; k < p.length; k++) {
                    p[k] = Float.parseFloat(n[k + 1]);
                }
                hands.add(new HandFrame(p, Boolean.parseBoolean(n[0]), 480, 640, time));
            }
            seen.computeIfAbsent(head[0], k -> new ArrayList<>()).add(new Scene(hands, face[2] == 0 ? null : face, 480, 640, time));
        }
        PoseLibrary models = TestAssets.poses();
        try (PrintWriter o = new PrintWriter(to + ".scenes")) {
            for (String target : seen.keySet()) {
                WordMatcher m = new WordMatcher(models.clip(target));
                for (String done : seen.keySet()) {
                    float best = 99;
                    m.clear();
                    for (Scene s : seen.get(done)) {
                        m.update(s);
                        best = Math.min(best, m.score());
                    }
                    o.println(target + "," + done + "," + best);
                }
            }
        }
    }
}
