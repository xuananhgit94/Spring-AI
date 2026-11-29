package com.example.learninghub.platform.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Imports one course from its YAML source (course.yml + lessons/*.yml) into the database.
 * <p>
 * Rows are upserted by their stable keys (course slug, chapter number, lesson slug), so ids stay
 * the same and learners' progress keeps pointing at the right lesson. Lessons that disappear from
 * the YAML are archived, never deleted. A course whose files did not change is skipped.
 */
@Component
public class CourseImporter {

    private static final Logger log = LoggerFactory.getLogger(CourseImporter.class);

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public CourseImporter(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** @return true when the course was (re)imported, false when it was already up to date */
    @Transactional
    public boolean importCourse(Resource courseFile) throws IOException {
        String courseYaml = courseFile.getContentAsString(StandardCharsets.UTF_8);
        JsonNode course = readYaml(courseYaml);
        String slug = course.path("slug").asString();

        // Read every lesson file in course order; the hash covers all of them
        List<String> lessonSlugs = new ArrayList<>();
        for (JsonNode chapter : course.path("chapters").values()) {
            for (JsonNode l : chapter.path("lessons").values()) lessonSlugs.add(l.asString());
        }
        List<JsonNode> lessons = new ArrayList<>();
        StringBuilder all = new StringBuilder(courseYaml);
        for (String lessonSlug : lessonSlugs) {
            String text = courseFile.createRelative("lessons/" + lessonSlug + ".yml").getContentAsString(StandardCharsets.UTF_8);
            all.append('\n').append(text);
            lessons.add(readYaml(text));
        }
        String hash = sha256(all.toString());

        String current = jdbc.sql("SELECT content_hash FROM course WHERE slug = :slug")
                .param("slug", slug).query(String.class).optional().orElse(null);
        if (hash.equals(current)) {
            log.info("Course '{}' is up to date ({} lessons)", slug, lessons.size());
            return false;
        }

        UUID courseId = upsertCourse(course);
        int lessonPosition = 0;
        int lessonIndex = 0;
        List<Integer> chapterNumbers = new ArrayList<>();
        int chapterPosition = 0;
        for (JsonNode chapter : course.path("chapters").values()) {
            UUID chapterId = upsertChapter(courseId, chapter, chapterPosition++);
            chapterNumbers.add(chapter.path("number").asInt());
            for (int i = 0; i < chapter.path("lessons").size(); i++) {
                JsonNode lesson = lessons.get(lessonIndex++);
                UUID lessonId = upsertLesson(courseId, chapterId, lesson, lessonPosition++);
                upsertExercise(lessonId, lesson.path("exercise"));
            }
        }

        // Anything no longer in the YAML is archived (progress rows that point at it are kept)
        jdbc.sql("UPDATE lesson SET archived_at = now() WHERE course_id = :c AND archived_at IS NULL AND slug NOT IN (:slugs)")
                .param("c", courseId).param("slugs", lessonSlugs).update();
        jdbc.sql("UPDATE chapter SET archived_at = now() WHERE course_id = :c AND archived_at IS NULL AND number NOT IN (:numbers)")
                .param("c", courseId).param("numbers", chapterNumbers).update();

        replaceGlossary(courseId, course.path("glossary"));

        jdbc.sql("UPDATE course SET content_hash = :h, updated_at = now() WHERE id = :id")
                .param("h", hash).param("id", courseId).update();
        log.info("Imported course '{}': {} chapters, {} lessons", slug, chapterNumbers.size(), lessons.size());
        return true;
    }

    private UUID upsertCourse(JsonNode c) {
        return jdbc.sql("""
                INSERT INTO course (slug, title, emoji, tagline, description, docs_url, settings, position)
                VALUES (:slug, :title, :emoji, :tagline, :description, :docsUrl, CAST(:settings AS jsonb), :position)
                ON CONFLICT (slug) DO UPDATE SET
                    title = EXCLUDED.title, emoji = EXCLUDED.emoji, tagline = EXCLUDED.tagline,
                    description = EXCLUDED.description, docs_url = EXCLUDED.docs_url,
                    settings = EXCLUDED.settings, position = EXCLUDED.position, updated_at = now()
                RETURNING id
                """)
                .param("slug", c.path("slug").asString())
                .param("title", c.path("title").asString())
                .param("emoji", text(c, "emoji"))
                .param("tagline", text(c, "tagline"))
                .param("description", text(c, "description"))
                .param("docsUrl", text(c, "docsUrl"))
                .param("settings", json.writeValueAsString(c.path("settings")))
                .param("position", c.path("position").asInt())
                .query(UUID.class).single();
    }

    private UUID upsertChapter(UUID courseId, JsonNode ch, int position) {
        return jdbc.sql("""
                INSERT INTO chapter (course_id, number, title, subtitle, emoji, position)
                VALUES (:course, :number, :title, :subtitle, :emoji, :position)
                ON CONFLICT (course_id, number) DO UPDATE SET
                    title = EXCLUDED.title, subtitle = EXCLUDED.subtitle, emoji = EXCLUDED.emoji,
                    position = EXCLUDED.position, archived_at = NULL
                RETURNING id
                """)
                .param("course", courseId)
                .param("number", ch.path("number").asInt())
                .param("title", ch.path("title").asString())
                .param("subtitle", text(ch, "subtitle"))
                .param("emoji", text(ch, "emoji"))
                .param("position", position)
                .query(UUID.class).single();
    }

    private UUID upsertLesson(UUID courseId, UUID chapterId, JsonNode l, int position) {
        return jdbc.sql("""
                INSERT INTO lesson (course_id, chapter_id, slug, title, summary, emoji, minutes, position, content)
                VALUES (:course, :chapter, :slug, :title, :summary, :emoji, :minutes, :position, CAST(:content AS jsonb))
                ON CONFLICT (course_id, slug) DO UPDATE SET
                    chapter_id = EXCLUDED.chapter_id, title = EXCLUDED.title, summary = EXCLUDED.summary,
                    emoji = EXCLUDED.emoji, minutes = EXCLUDED.minutes, position = EXCLUDED.position,
                    content = EXCLUDED.content, archived_at = NULL, updated_at = now()
                RETURNING id
                """)
                .param("course", courseId)
                .param("chapter", chapterId)
                .param("slug", l.path("slug").asString())
                .param("title", l.path("title").asString())
                .param("summary", text(l, "summary"))
                .param("emoji", text(l, "emoji"))
                .param("minutes", l.path("minutes").asInt())
                .param("position", position)
                .param("content", json.writeValueAsString(l.path("content")))
                .query(UUID.class).single();
    }

    private void upsertExercise(UUID lessonId, JsonNode ex) {
        if (ex.isMissingNode() || ex.isNull()) {
            jdbc.sql("UPDATE exercise SET archived_at = now() WHERE lesson_id = :l AND archived_at IS NULL")
                    .param("l", lessonId).update();
            return;
        }
        jdbc.sql("""
                INSERT INTO exercise (lesson_id, slug, level, title, requirement_count, content)
                VALUES (:lesson, 'main', :level, :title, :count, CAST(:content AS jsonb))
                ON CONFLICT (lesson_id, slug) DO UPDATE SET
                    level = EXCLUDED.level, title = EXCLUDED.title,
                    requirement_count = EXCLUDED.requirement_count, content = EXCLUDED.content, archived_at = NULL
                """)
                .param("lesson", lessonId)
                .param("level", ex.path("level").asInt())
                .param("title", ex.path("title").asString())
                .param("count", ex.path("requirements").size())
                .param("content", json.writeValueAsString(ex))
                .update();
    }

    // Glossary terms carry no progress, so they are simply replaced
    private void replaceGlossary(UUID courseId, JsonNode glossary) {
        jdbc.sql("DELETE FROM glossary_term WHERE course_id = :c").param("c", courseId).update();
        for (JsonNode g : glossary.values()) {
            jdbc.sql("""
                    INSERT INTO glossary_term (course_id, term, definition, lesson_id)
                    VALUES (:c, :term, :definition,
                            (SELECT id FROM lesson WHERE course_id = :c AND slug = :lesson))
                    """)
                    .param("c", courseId)
                    .param("term", g.path("term").asString())
                    .param("definition", g.path("definition").asString())
                    .param("lesson", text(g, "lesson"))
                    .update();
        }
    }

    // SafeConstructor builds only plain maps, lists, strings and numbers (no arbitrary types)
    private JsonNode readYaml(String text) {
        Object data = new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
        return json.valueToTree(data);
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? null : v.asString();
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
