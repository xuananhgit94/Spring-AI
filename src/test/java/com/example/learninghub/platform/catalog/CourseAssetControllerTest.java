package com.example.learninghub.platform.catalog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;

class CourseAssetControllerTest {

    private final CourseAssetController controller = new CourseAssetController();

    @Test
    void servesImageFromCourseAssets() {
        var res = controller.asset("spring-ai", "advisors-flow.jpg");
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(res.getBody()).isNotNull();
    }

    @Test
    void rejectsTraversalAndNonImages() {
        assertThat(controller.asset("spring-ai", "../course.yml").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.asset("..", "advisors-flow.jpg").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.asset("spring-ai", "course.yml").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.asset("spring-ai", "missing.png").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyFigureReferencedByLessonsExists() throws Exception {
        var dir = Path.of("src/main/resources/courses/spring-ai/lessons");
        int figures = 0;
        try (var files = Files.list(dir)) {
            for (var f : files.toList()) {
                Map<String, Object> lesson = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(f));
                var content = (Map<String, Object>) lesson.get("content");
                var figs = (List<Map<String, Object>>) content.getOrDefault("figures", List.of());
                for (var fig : figs) {
                    figures++;
                    assertThat(fig.get("caption")).as("caption in %s", f.getFileName()).isNotNull();
                    assertThat(controller.asset("spring-ai", (String) fig.get("src")).getStatusCode())
                            .as("%s references %s", f.getFileName(), fig.get("src")).isEqualTo(HttpStatus.OK);
                }
            }
        }
        assertThat(figures).isEqualTo(11);
    }
}
