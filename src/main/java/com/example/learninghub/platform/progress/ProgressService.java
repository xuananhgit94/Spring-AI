package com.example.learninghub.platform.progress;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * Learning progress of one user. Every write is idempotent: repeating it changes nothing and
 * awards no extra XP, thanks to the (user, source_type, source_ref) key of the XP ledger.
 */
@Service
public class ProgressService {

    public static final int XP_LESSON = 100;
    public static final int XP_DEMO = 20;
    public static final int XP_EXERCISE = 80;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public ProgressService(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    record LessonRef(UUID courseId, UUID lessonId) {}

    public record Progress(List<String> completed, List<String> demos, Map<String, List<Boolean>> exerciseChecks,
                           List<String> exercisesDone, int xp) {}

    public record Award(boolean awarded, int points) {}

    public Progress progress(UUID user, String courseSlug) {
        UUID courseId = courseId(courseSlug);
        List<String> completed = jdbc.sql("""
                SELECT l.slug FROM lesson_progress lp JOIN lesson l ON l.id = lp.lesson_id
                WHERE lp.user_id = :u AND l.course_id = :c AND lp.quiz_passed_at IS NOT NULL ORDER BY l.position
                """).param("u", user).param("c", courseId).query(String.class).list();
        List<String> demos = jdbc.sql("""
                SELECT l.slug || ':' || d.demo_key FROM demo_run d JOIN lesson l ON l.id = d.lesson_id
                WHERE d.user_id = :u AND l.course_id = :c
                """).param("u", user).param("c", courseId).query(String.class).list();

        Map<String, List<Boolean>> checks = new LinkedHashMap<>();
        List<String> exercisesDone = new java.util.ArrayList<>();
        jdbc.sql("""
                SELECT l.slug, array_to_json(ep.checked)::text AS checked, ep.completed_at IS NOT NULL AS done
                FROM exercise_progress ep JOIN exercise e ON e.id = ep.exercise_id JOIN lesson l ON l.id = e.lesson_id
                WHERE ep.user_id = :u AND l.course_id = :c
                """).param("u", user).param("c", courseId)
                .query(rs -> {
                    String slug = rs.getString("slug");
                    List<Boolean> flags = new java.util.ArrayList<>();
                    for (var node : json.readTree(rs.getString("checked")).values()) flags.add(node.asBoolean());
                    checks.put(slug, flags);
                    if (rs.getBoolean("done")) exercisesDone.add(slug);
                });
        return new Progress(completed, demos, checks, exercisesDone, xp(user, courseId));
    }

    @Transactional
    public Award passQuiz(UUID user, String courseSlug, String lessonSlug) {
        LessonRef ref = lesson(courseSlug, lessonSlug);
        jdbc.sql("""
                INSERT INTO lesson_progress (user_id, lesson_id, quiz_passed_at) VALUES (:u, :l, now())
                ON CONFLICT (user_id, lesson_id) DO UPDATE
                SET quiz_passed_at = coalesce(lesson_progress.quiz_passed_at, now()), updated_at = now()
                """).param("u", user).param("l", ref.lessonId()).update();
        touchEnrollment(user, ref);
        markCourseCompletedIfDone(user, ref.courseId());
        return award(user, ref.courseId(), "LESSON_QUIZ", ref.lessonId().toString(), XP_LESSON);
    }

    @Transactional
    public Award recordDemo(UUID user, String courseSlug, String lessonSlug, String demoKey) {
        LessonRef ref = lesson(courseSlug, lessonSlug);
        jdbc.sql("""
                INSERT INTO demo_run (user_id, lesson_id, demo_key) VALUES (:u, :l, :d)
                ON CONFLICT DO NOTHING
                """).param("u", user).param("l", ref.lessonId()).param("d", demoKey).update();
        touchEnrollment(user, ref);
        return award(user, ref.courseId(), "DEMO_RUN", ref.lessonId() + ":" + demoKey, XP_DEMO);
    }

    @Transactional
    public Award saveExercise(UUID user, String courseSlug, String lessonSlug, List<Boolean> checked, boolean completed) {
        LessonRef ref = lesson(courseSlug, lessonSlug);
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT id, requirement_count FROM exercise WHERE lesson_id = :l AND archived_at IS NULL ORDER BY slug LIMIT 1
                """).param("l", ref.lessonId()).query().listOfRows();
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bài học này không có bài tập");
        UUID exerciseId = (UUID) rows.getFirst().get("id");
        int count = ((Number) rows.getFirst().get("requirement_count")).intValue();
        if (checked.size() > count) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài tập chỉ có " + count + " yêu cầu");
        }

        jdbc.sql("""
                INSERT INTO exercise_progress (user_id, exercise_id, checked, completed_at)
                VALUES (:u, :e, CAST(:checked AS boolean[]), CASE WHEN :done THEN now() END)
                ON CONFLICT (user_id, exercise_id) DO UPDATE SET
                    checked = EXCLUDED.checked,
                    completed_at = coalesce(exercise_progress.completed_at, EXCLUDED.completed_at),
                    updated_at = now()
                """).param("u", user).param("e", exerciseId).param("checked", pgBooleanArray(checked))
                .param("done", completed).update();
        touchEnrollment(user, ref);
        return completed ? award(user, ref.courseId(), "EXERCISE", exerciseId.toString(), XP_EXERCISE) : new Award(false, 0);
    }

    @Transactional
    public void visit(UUID user, String courseSlug, String lessonSlug) {
        touchEnrollment(user, lesson(courseSlug, lessonSlug));
    }

    /** Clears one course for one user; other courses and users are untouched. */
    @Transactional
    public void reset(UUID user, String courseSlug) {
        UUID c = courseId(courseSlug);
        String inCourse = "IN (SELECT id FROM lesson WHERE course_id = :c)";
        jdbc.sql("DELETE FROM lesson_progress WHERE user_id = :u AND lesson_id " + inCourse).param("u", user).param("c", c).update();
        jdbc.sql("DELETE FROM demo_run WHERE user_id = :u AND lesson_id " + inCourse).param("u", user).param("c", c).update();
        jdbc.sql("DELETE FROM exercise_progress WHERE user_id = :u AND exercise_id IN (SELECT e.id FROM exercise e JOIN lesson l ON l.id = e.lesson_id WHERE l.course_id = :c)")
                .param("u", user).param("c", c).update();
        jdbc.sql("DELETE FROM xp_event WHERE user_id = :u AND course_id = :c").param("u", user).param("c", c).update();
        jdbc.sql("DELETE FROM enrollment WHERE user_id = :u AND course_id = :c").param("u", user).param("c", c).update();
    }

    public int totalXp(UUID user) {
        return jdbc.sql("SELECT coalesce(sum(points), 0) FROM xp_event WHERE user_id = :u")
                .param("u", user).query(Integer.class).single();
    }

    // ---------------------------------------------------------------- helpers

    private Award award(UUID user, UUID courseId, String type, String ref, int points) {
        int inserted = jdbc.sql("""
                INSERT INTO xp_event (user_id, course_id, source_type, source_ref, points)
                VALUES (:u, :c, :t, :r, :p) ON CONFLICT (user_id, source_type, source_ref) DO NOTHING
                """).param("u", user).param("c", courseId).param("t", type).param("r", ref).param("p", points).update();
        return new Award(inserted == 1, inserted == 1 ? points : 0);
    }

    private void touchEnrollment(UUID user, LessonRef ref) {
        jdbc.sql("""
                INSERT INTO enrollment (user_id, course_id, last_lesson_id) VALUES (:u, :c, :l)
                ON CONFLICT (user_id, course_id) DO UPDATE SET last_lesson_id = EXCLUDED.last_lesson_id, last_active_at = now()
                """).param("u", user).param("c", ref.courseId()).param("l", ref.lessonId()).update();
    }

    private void markCourseCompletedIfDone(UUID user, UUID courseId) {
        jdbc.sql("""
                UPDATE enrollment SET completed_at = coalesce(completed_at, now())
                WHERE user_id = :u AND course_id = :c
                  AND NOT EXISTS (SELECT 1 FROM lesson l
                                  WHERE l.course_id = :c AND l.archived_at IS NULL
                                    AND NOT EXISTS (SELECT 1 FROM lesson_progress lp
                                                    WHERE lp.user_id = :u AND lp.lesson_id = l.id
                                                      AND lp.quiz_passed_at IS NOT NULL))
                """).param("u", user).param("c", courseId).update();
    }

    private int xp(UUID user, UUID courseId) {
        return jdbc.sql("SELECT coalesce(sum(points), 0) FROM xp_event WHERE user_id = :u AND course_id = :c")
                .param("u", user).param("c", courseId).query(Integer.class).single();
    }

    private UUID courseId(String slug) {
        return jdbc.sql("SELECT id FROM course WHERE slug = :s").param("s", slug).query(UUID.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có khóa học: " + slug));
    }

    LessonRef lesson(String courseSlug, String lessonSlug) {
        return jdbc.sql("""
                SELECT l.course_id, l.id FROM lesson l JOIN course c ON c.id = l.course_id
                WHERE c.slug = :c AND l.slug = :l AND l.archived_at IS NULL
                """).param("c", courseSlug).param("l", lessonSlug)
                .query((rs, i) -> new LessonRef(rs.getObject("course_id", UUID.class), rs.getObject("id", UUID.class)))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có bài học: " + courseSlug + "/" + lessonSlug));
    }

    // PostgreSQL array literal, e.g. {t,f,t}; avoids driver-specific array binding
    private static String pgBooleanArray(List<Boolean> values) {
        StringJoiner j = new StringJoiner(",", "{", "}");
        for (Boolean b : values) j.add(Boolean.TRUE.equals(b) ? "t" : "f");
        return j.toString();
    }
}
