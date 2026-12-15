package com.rpm.jejurun.course;

import com.rpm.jejurun.rpm.RpmDataRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CourseController {

    private final CourseRepository courses;
    private final RpmDataRepository rpm;

    public CourseController(CourseRepository courses, RpmDataRepository rpm) {
        this.courses = courses;
        this.rpm = rpm;
    }

    @GetMapping("/courses")
    public List<Course> list() {
        return courses.findAll();
    }

    @GetMapping("/courses/{id}")
    public ResponseEntity<Course> get(@PathVariable String id) {
        return ResponseEntity.of(courses.findById(id));
    }

    /** 스테이션 마커, 장비 목록, 문의처 (예시 데이터) */
    @GetMapping("/rpm")
    public Map<String, Object> rpmInfo() {
        return Map.of(
                "stations", rpm.stations(),
                "gearCatalog", rpm.gearCatalog(),
                "contact", rpm.contact(),
                "sampleData", true);
    }
}
