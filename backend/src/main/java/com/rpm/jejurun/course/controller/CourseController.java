package com.rpm.jejurun.course.controller;

import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.agent.tools.CutRouteTool;
import com.rpm.jejurun.rpm.RpmDataRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CourseController {

    private final CourseRepository courses;
    private final RpmDataRepository rpm;
    private final CutRouteTool cutRoute;

    public CourseController(CourseRepository courses, RpmDataRepository rpm, CutRouteTool cutRoute) {
        this.courses = courses;
        this.rpm = rpm;
        this.cutRoute = cutRoute;
    }

    @GetMapping("/courses")
    public List<Course> list() {
        return courses.findAll();
    }

    @GetMapping("/courses/{id}")
    public ResponseEntity<Course> get(@PathVariable String id) {
        return ResponseEntity.of(courses.findById(id));
    }

    /** 공유 링크·즐겨찾기의 구간 (#32). cut_route 결과와 같은 모양 */
    @GetMapping("/courses/{id}/segment")
    public Map<String, Object> segment(@PathVariable String id, @RequestParam double from, @RequestParam double to,
                                       @RequestParam(defaultValue = "false") boolean reverse,
                                       @RequestParam(defaultValue = "false") boolean roundTrip) {
        Course course = courses.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            return cutRoute.segment(course, from, to, reverse, roundTrip);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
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
