package com.rpm.jejurun.health;

import com.rpm.jejurun.course.repository.CourseRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 배포용 상태 확인 (#35). Caddy와 배포 스크립트가 blue/green 중 살아 있는 쪽을 고를 때 씁니다.
 * 코스 데이터를 읽었으면 UP. 외부 API(기상청·Gemini 등)는 부르지 않습니다 (느리거나 호출 수가 늘어나서).
 */
@RestController
public class HealthController {

    private final CourseRepository courses;

    public HealthController(CourseRepository courses) {
        this.courses = courses;
    }

    @GetMapping("/api/health")
    public ResponseEntity<Map<String, Object>> health() {
        int count = courses.findAll().size();
        Map<String, Object> body = Map.of("status", count > 0 ? "UP" : "DOWN", "courses", count);
        return count > 0 ? ResponseEntity.ok(body) : ResponseEntity.status(503).body(body);
    }
}
