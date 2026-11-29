package com.example.learninghub.platform;

import com.example.learninghub.platform.catalog.CatalogController;
import com.example.learninghub.platform.catalog.CourseImporter;
import com.example.learninghub.platform.progress.ProgressService;
import com.example.learninghub.platform.user.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real schema (Flyway), the YAML course import and the progress rules against PostgreSQL
 * in Docker. Skipped automatically when Docker is not available.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Platform: database, course import and progress")
class PlatformIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired CatalogController catalog;
    @Autowired CourseImporter importer;
    @Autowired ProgressService progress;
    @Autowired CurrentUser me;

    UUID user;

    @BeforeEach
    void cleanProgress() {
        user = me.id();
        progress.reset(user, "spring-ai");
    }

    @Test
    @DisplayName("Imports the Spring AI course from YAML at startup")
    void courseIsImported() {
        List<CatalogController.CourseSummary> courses = catalog.courses();
        assertThat(courses).extracting(CatalogController.CourseSummary::slug).contains("spring-ai");
        assertThat(courses.getFirst().lessonCount()).isEqualTo(21);

        CatalogController.CourseDetail course = catalog.course("spring-ai");
        assertThat(course.chapters()).hasSize(6);
        assertThat(course.glossary()).isNotEmpty();

        CatalogController.LessonDetail memory = catalog.lesson("spring-ai", "memory");
        assertThat(memory.content().path("quiz").size()).isPositive();
        assertThat(memory.exercise().path("title").asString()).contains("Session Memory");
        assertThat(memory.prev().slug()).isEqualTo("recursive-advisors");
    }

    @Test
    @DisplayName("Re-import is skipped when the YAML did not change")
    void reimportIsSkippedWhenUnchanged() throws Exception {
        assertThat(importer.importCourse(new ClassPathResource("courses/spring-ai/course.yml"))).isFalse();
    }

    @Test
    @DisplayName("XP is awarded once per lesson quiz, demo and exercise")
    void awardsAreIdempotent() {
        assertThat(progress.passQuiz(user, "spring-ai", "memory").awarded()).isTrue();
        assertThat(progress.passQuiz(user, "spring-ai", "memory").awarded()).isFalse();
        assertThat(progress.recordDemo(user, "spring-ai", "memory", "mem").points()).isEqualTo(ProgressService.XP_DEMO);
        assertThat(progress.recordDemo(user, "spring-ai", "memory", "mem").awarded()).isFalse();
        assertThat(progress.saveExercise(user, "spring-ai", "memory", List.of(true, true, true, true), true).awarded()).isTrue();
        assertThat(progress.saveExercise(user, "spring-ai", "memory", List.of(true, true, true, true), true).awarded()).isFalse();

        ProgressService.Progress p = progress.progress(user, "spring-ai");
        assertThat(p.completed()).containsExactly("memory");
        assertThat(p.demos()).containsExactly("memory:mem");
        assertThat(p.exerciseChecks().get("memory")).containsExactly(true, true, true, true);
        assertThat(p.xp()).isEqualTo(ProgressService.XP_LESSON + ProgressService.XP_DEMO + ProgressService.XP_EXERCISE);
    }

    @Test
    @DisplayName("Reset clears one course's progress and XP")
    void resetClearsCourse() {
        progress.passQuiz(user, "spring-ai", "first-call");
        progress.reset(user, "spring-ai");

        ProgressService.Progress p = progress.progress(user, "spring-ai");
        assertThat(p.completed()).isEmpty();
        assertThat(p.xp()).isZero();
        assertThat(progress.totalXp(user)).isZero();
    }

    @Test
    @DisplayName("Rejects unknown lessons and too many exercise checks")
    void validatesInput() {
        assertThatThrownBy(() -> progress.passQuiz(user, "spring-ai", "does-not-exist"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        List<Boolean> tooMany = Collections.nCopies(10, true);
        assertThatThrownBy(() -> progress.saveExercise(user, "spring-ai", "memory", tooMany, false))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
    }
}
