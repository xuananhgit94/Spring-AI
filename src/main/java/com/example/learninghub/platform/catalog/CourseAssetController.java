package com.example.learninghub.platform.catalog;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Serves a course's images (diagrams in lessons) from {@code resources/courses/<course>/assets/},
 * so images live next to the course YAML that references them.
 * Names are whitelisted: no path traversal, only the assets folder is reachable.
 */
@RestController
public class CourseAssetController {

    private static final Pattern SLUG = Pattern.compile("[a-z0-9-]+");
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_-]+\\.(png|jpg|jpeg|svg|gif|webp)");

    @GetMapping("/api/courses/{course}/assets/{file:.+}")
    public ResponseEntity<Resource> asset(@PathVariable String course, @PathVariable String file) {
        if (!SLUG.matcher(course).matches() || !FILE.matcher(file).matches()) {
            return ResponseEntity.notFound().build();
        }
        Resource res = new ClassPathResource("courses/" + course + "/assets/" + file);
        if (!res.exists()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaTypeFactory.getMediaType(file).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)))
                .body(res);
    }
}
