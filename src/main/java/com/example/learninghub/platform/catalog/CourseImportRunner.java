package com.example.learninghub.platform.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/**
 * At startup, (re)imports every course found at {@code learninghub.content-location}.
 * Adding a course = adding a folder with a course.yml and its lessons; no code change.
 */
@Component
public class CourseImportRunner implements ApplicationRunner {

    private final CourseImporter importer;
    private final String location;

    public CourseImportRunner(CourseImporter importer, @Value("${learninghub.content-location}") String location) {
        this.importer = importer;
        this.location = location;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Resource[] courses = new PathMatchingResourcePatternResolver().getResources(location);
        for (Resource course : courses) {
            importer.importCourse(course);
        }
    }
}
