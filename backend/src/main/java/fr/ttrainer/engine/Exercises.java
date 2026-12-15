package fr.ttrainer.engine;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Base d'exercices de renforcement (fichier exercises.json) : muscles, matériel, conseils d'exécution. */
public final class Exercises {
    public static final Set<String> MUSCLES = Set.of("chest", "shoulders", "biceps", "triceps", "forearms", "abs", "obliques", "traps",
            "lats", "lower_back", "glutes", "quads", "hamstrings", "adductors", "calves", "hip_flexors");

    /** @param media vidéo ou GIF de démonstration servi par le site (par exemple /exercises/squat.mp4), facultatif */
    public record Exercise(String id, String name, List<String> muscles, List<String> secondary, String equipment,
                           List<String> tips, String mistake, String media) {}

    private static final Map<String, Exercise> ALL = load();

    private Exercises() {}

    private static Map<String, Exercise> load() {
        try (InputStream in = Exercises.class.getResourceAsStream("/exercises.json")) {
            List<Exercise> list = JsonMapper.shared().readValue(in, new TypeReference<>() {});
            Map<String, Exercise> map = new LinkedHashMap<>();
            for (Exercise e : list) {
                if (map.put(e.id(), e) != null) throw new IllegalStateException("exercice en double : " + e.id());
                for (String m : e.muscles()) if (!MUSCLES.contains(m)) throw new IllegalStateException(e.id() + " : muscle inconnu " + m);
                for (String m : e.secondary()) if (!MUSCLES.contains(m)) throw new IllegalStateException(e.id() + " : muscle inconnu " + m);
                if (e.media() != null && !e.media().matches("/exercises/[a-z0-9_-]+\\.(mp4|webm|gif)")) throw new IllegalStateException(e.id() + " : média hors du site " + e.media());
            }
            return Map.copyOf(map);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<Exercise> all() { return ALL.values().stream().sorted(java.util.Comparator.comparing(Exercise::name)).toList(); }

    public static boolean exists(String id) { return ALL.containsKey(id); }

    public static Exercise get(String id) {
        Exercise e = ALL.get(id);
        if (e == null) throw new IllegalArgumentException("exercice inconnu : " + id);
        return e;
    }
}
