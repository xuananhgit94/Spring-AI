package com.example.learninghub.platform.catalog;

import com.example.learninghub.platform.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only catalog API used by the AI-UI front end:
 * the course list (with my progress), one course's outline, and one lesson's full content.
 */
@RestController
@RequestMapping("/api/courses")
public class CatalogController {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final CurrentUser me;

    public CatalogController(JdbcClient jdbc, JsonMapper json, CurrentUser me) {
        this.jdbc = jdbc;
        this.json = json;
        this.me = me;
    }

    public record CourseSummary(String slug, String title, String emoji, String tagline,
                                int lessonCount, int completed, int xp, String lastLesson) {}

    @GetMapping
    public List<CourseSummary> courses() {
        return jdbc.sql("""
                SELECT c.slug, c.title, c.emoji, c.tagline,
                       (SELECT count(*) FROM lesson l WHERE l.course_id = c.id AND l.archived_at IS NULL) AS lesson_count,
                       (SELECT count(*) FROM lesson_progress lp JOIN lesson l ON l.id = lp.lesson_id
                         WHERE lp.user_id = :u AND l.course_id = c.id AND l.archived_at IS NULL
                           AND lp.quiz_passed_at IS NOT NULL) AS completed,
                       (SELECT coalesce(sum(x.points), 0) FROM xp_event x WHERE x.user_id = :u AND x.course_id = c.id) AS xp,
                       (SELECT l.slug FROM enrollment e JOIN lesson l ON l.id = e.last_lesson_id
                         WHERE e.user_id = :u AND e.course_id = c.id) AS last_lesson
                FROM course c
                WHERE c.status = 'PUBLISHED'
                ORDER BY c.position, c.title
                """)
                .param("u", me.id())
                .query((rs, i) -> new CourseSummary(rs.getString("slug"), rs.getString("title"), rs.getString("emoji"),
                        rs.getString("tagline"), rs.getInt("lesson_count"), rs.getInt("completed"), rs.getInt("xp"),
                        rs.getString("last_lesson")))
                .list();
    }

    public record LessonRef(String slug, String title, String summary, String emoji, int minutes, boolean hasExercise,
                            JsonNode skills) {}
    public record Chapter(int number, String title, String subtitle, String emoji, List<LessonRef> lessons) {}
    public record GlossaryTerm(String term, String definition, String lesson) {}
    public record CourseDetail(String slug, String title, String emoji, String tagline, String description,
                               String docsUrl, JsonNode settings, List<Chapter> chapters, List<GlossaryTerm> glossary) {}

    @GetMapping("/{slug}")
    public CourseDetail course(@PathVariable String slug) {
        UUID courseId = courseId(slug);
        Map<String, Object> c = jdbc.sql("SELECT title, emoji, tagline, description, docs_url, settings::text AS settings FROM course WHERE id = :id")
                .param("id", courseId).query().singleRow();

        Map<Integer, Chapter> chapters = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT ch.number, ch.title AS ch_title, ch.subtitle, ch.emoji AS ch_emoji,
                       l.slug, l.title, l.summary, l.emoji, l.minutes, (l.content->'skills')::text AS skills,
                       EXISTS (SELECT 1 FROM exercise e WHERE e.lesson_id = l.id AND e.archived_at IS NULL) AS has_exercise
                FROM lesson l JOIN chapter ch ON ch.id = l.chapter_id
                WHERE l.course_id = :c AND l.archived_at IS NULL
                ORDER BY ch.position, l.position
                """)
                .param("c", courseId)
                .query(rs -> {
                    int number = rs.getInt("number");
                    Chapter ch = chapters.get(number);
                    if (ch == null) {
                        ch = new Chapter(number, rs.getString("ch_title"), rs.getString("subtitle"), rs.getString("ch_emoji"), new ArrayList<>());
                        chapters.put(number, ch);
                    }
                    ch.lessons().add(new LessonRef(rs.getString("slug"), rs.getString("title"), rs.getString("summary"),
                            rs.getString("emoji"), rs.getInt("minutes"), rs.getBoolean("has_exercise"),
                            json.readTree(rs.getString("skills") == null ? "[]" : rs.getString("skills"))));
                });

        List<GlossaryTerm> glossary = jdbc.sql("""
                SELECT g.term, g.definition, l.slug FROM glossary_term g LEFT JOIN lesson l ON l.id = g.lesson_id
                WHERE g.course_id = :c ORDER BY lower(g.term)
                """)
                .param("c", courseId)
                .query((rs, i) -> new GlossaryTerm(rs.getString("term"), rs.getString("definition"), rs.getString("slug")))
                .list();

        return new CourseDetail(slug, (String) c.get("title"), (String) c.get("emoji"), (String) c.get("tagline"),
                (String) c.get("description"), (String) c.get("docs_url"), json.readTree((String) c.get("settings")),
                new ArrayList<>(chapters.values()), glossary);
    }

    public record Neighbour(String slug, String title, String emoji) {}
    public record LessonDetail(String slug, String title, String summary, String emoji, int minutes,
                               int chapterNumber, String chapterTitle, int index, int total,
                               Neighbour prev, Neighbour next, JsonNode content, JsonNode exercise) {}

    @GetMapping("/{slug}/lessons/{lessonSlug}")
    public LessonDetail lesson(@PathVariable String slug, @PathVariable String lessonSlug) {
        UUID courseId = courseId(slug);
        List<Neighbour> order = jdbc.sql("SELECT slug, title, emoji FROM lesson WHERE course_id = :c AND archived_at IS NULL ORDER BY position")
                .param("c", courseId)
                .query((rs, i) -> new Neighbour(rs.getString("slug"), rs.getString("title"), rs.getString("emoji")))
                .list();
        int index = -1;
        for (int i = 0; i < order.size(); i++) if (order.get(i).slug().equals(lessonSlug)) index = i;
        if (index < 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có bài học: " + lessonSlug);

        Map<String, Object> l = jdbc.sql("""
                SELECT l.title, l.summary, l.emoji, l.minutes, l.content::text AS content,
                       ch.number, ch.title AS ch_title,
                       (SELECT e.content::text FROM exercise e WHERE e.lesson_id = l.id AND e.archived_at IS NULL
                         ORDER BY e.slug LIMIT 1) AS exercise
                FROM lesson l JOIN chapter ch ON ch.id = l.chapter_id
                WHERE l.course_id = :c AND l.slug = :s
                """)
                .param("c", courseId).param("s", lessonSlug).query().singleRow();

        String exercise = (String) l.get("exercise");
        return new LessonDetail(lessonSlug, (String) l.get("title"), (String) l.get("summary"), (String) l.get("emoji"),
                ((Number) l.get("minutes")).intValue(), ((Number) l.get("number")).intValue(), (String) l.get("ch_title"),
                index, order.size(), index > 0 ? order.get(index - 1) : null,
                index < order.size() - 1 ? order.get(index + 1) : null,
                json.readTree((String) l.get("content")), exercise == null ? null : json.readTree(exercise));
    }

    private UUID courseId(String slug) {
        return jdbc.sql("SELECT id FROM course WHERE slug = :s AND status = 'PUBLISHED'")
                .param("s", slug).query(UUID.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có khóa học: " + slug));
    }
}
