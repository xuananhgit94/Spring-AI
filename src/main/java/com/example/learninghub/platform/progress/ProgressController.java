package com.example.learninghub.platform.progress;

import com.example.learninghub.platform.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * "Me" API: everything about the current learner. Paths never contain a user id, so when login
 * arrives only {@link CurrentUser} changes and a learner can never touch someone else's data.
 */
@RestController
@RequestMapping("/api/me")
public class ProgressController {

    private final ProgressService progress;
    private final CurrentUser me;
    private final JdbcClient jdbc;

    public ProgressController(ProgressService progress, CurrentUser me, JdbcClient jdbc) {
        this.progress = progress;
        this.me = me;
        this.jdbc = jdbc;
    }

    public record Me(UUID id, String email, String displayName, String role, int xp) {}

    @GetMapping
    public Me me() {
        UUID id = me.id();
        return jdbc.sql("SELECT email, display_name, role FROM app_user WHERE id = :id").param("id", id)
                .query((rs, i) -> new Me(id, rs.getString("email"), rs.getString("display_name"), rs.getString("role"),
                        progress.totalXp(id)))
                .single();
    }

    @GetMapping("/courses/{course}/progress")
    public ProgressService.Progress progress(@PathVariable String course) {
        return progress.progress(me.id(), course);
    }

    @DeleteMapping("/courses/{course}/progress")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@PathVariable String course) {
        progress.reset(me.id(), course);
    }

    @PutMapping("/courses/{course}/lessons/{lesson}/visit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void visit(@PathVariable String course, @PathVariable String lesson) {
        progress.visit(me.id(), course, lesson);
    }

    @PutMapping("/courses/{course}/lessons/{lesson}/quiz")
    public ProgressService.Award quiz(@PathVariable String course, @PathVariable String lesson) {
        return progress.passQuiz(me.id(), course, lesson);
    }

    @PutMapping("/courses/{course}/lessons/{lesson}/demos/{demo}")
    public ProgressService.Award demo(@PathVariable String course, @PathVariable String lesson, @PathVariable String demo) {
        return progress.recordDemo(me.id(), course, lesson, demo);
    }

    public record ExerciseState(List<Boolean> checked, boolean completed) {}

    @PutMapping("/courses/{course}/lessons/{lesson}/exercise")
    public ProgressService.Award exercise(@PathVariable String course, @PathVariable String lesson, @RequestBody ExerciseState body) {
        return progress.saveExercise(me.id(), course, lesson, body.checked() == null ? List.of() : body.checked(), body.completed());
    }

    /**
     * One-time import of the progress the browser kept in localStorage before the database existed.
     * Keys look like "spring-ai/memory" (and "spring-ai/memory:mem" for demos). Unknown lessons are skipped.
     */
    public record LegacyProgress(Map<String, Boolean> completed, Map<String, Boolean> demosRun,
                                 Map<String, List<Boolean>> exerciseChecks, Map<String, Boolean> exercisesDone) {}

    public record ImportResult(int imported, int skipped) {}

    @PostMapping("/import")
    public ImportResult importLegacy(@RequestBody LegacyProgress legacy) {
        UUID u = me.id();
        int ok = 0, skipped = 0;
        for (String key : keys(legacy.completed())) {
            String[] p = key.split("/", 2);
            if (p.length == 2 && run(() -> progress.passQuiz(u, p[0], p[1]))) ok++; else skipped++;
        }
        for (String key : keys(legacy.demosRun())) {
            String[] p = key.split("/", 2);
            String[] ld = p.length == 2 ? p[1].split(":", 2) : new String[0];
            if (ld.length == 2 && run(() -> progress.recordDemo(u, p[0], ld[0], ld[1]))) ok++; else skipped++;
        }
        Map<String, List<Boolean>> checks = legacy.exerciseChecks() == null ? Map.of() : legacy.exerciseChecks();
        Map<String, Boolean> done = legacy.exercisesDone() == null ? Map.of() : legacy.exercisesDone();
        java.util.Set<String> exerciseKeys = new java.util.HashSet<>(checks.keySet());
        exerciseKeys.addAll(keys(done));
        for (String key : exerciseKeys) {
            String[] p = key.split("/", 2);
            List<Boolean> flags = checks.getOrDefault(key, List.of());
            if (p.length == 2 && run(() -> progress.saveExercise(u, p[0], p[1], flags, Boolean.TRUE.equals(done.get(key))))) ok++;
            else skipped++;
        }
        return new ImportResult(ok, skipped);
    }

    private static List<String> keys(Map<String, Boolean> m) {
        return m == null ? List.of() : m.entrySet().stream().filter(e -> Boolean.TRUE.equals(e.getValue())).map(Map.Entry::getKey).toList();
    }

    private static boolean run(Runnable r) {
        try {
            r.run();
            return true;
        } catch (RuntimeException e) {   // lesson no longer exists, bad key...: skip it
            return false;
        }
    }
}
