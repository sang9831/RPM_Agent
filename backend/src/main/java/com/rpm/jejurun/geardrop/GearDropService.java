package com.rpm.jejurun.geardrop;

import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * 기어 드롭 신청 요청을 gear_drop_requests 테이블에 저장 (#34).
 * 신청 버튼은 예약 확정이 아니라 신청 요청이며, RPM이 확인해야 확정됩니다.
 * DB 설정이 없으면(로컬 개발) 저장하지 않고 경고만 남깁니다. DB가 있는데 저장하지 못하면 신청은 실패합니다.
 * TODO: 알림 채널(이메일/웹훅)은 RPM과 합의 후 구현
 */
@Service
public class GearDropService {

    private static final Logger log = LoggerFactory.getLogger(GearDropService.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    public record Submitted(String id, String status, Instant createdAt, GearDropRequest request, String contact) {}

    private final RpmDataRepository rpm;
    private final CourseRepository courses;
    private final JdbcClient db;        // DB 설정이 없으면 null

    @Autowired
    public GearDropService(RpmDataRepository rpm, CourseRepository courses, ObjectProvider<JdbcClient> db) {
        this(rpm, courses, db.getIfAvailable());
    }

    GearDropService(RpmDataRepository rpm, CourseRepository courses, JdbcClient db) {
        this.rpm = rpm;
        this.courses = courses;
        this.db = db;
    }

    public Submitted submit(GearDropRequest req) {
        if (!courses.exists(req.courseId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "알 수 없는 코스예요");
        }
        if (!req.items().stream().allMatch(i -> rpm.gearCatalog().stream().anyMatch(g -> g.id().equals(i.gearId())))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "알 수 없는 장비예요");
        }
        UUID id = UUID.randomUUID();
        Submitted s = new Submitted(id.toString(), "REQUESTED", Instant.now(), req, rpm.contact());
        if (db == null) {
            log.warn("DB 설정이 없어 신청을 저장하지 않았습니다 id={}", id);
            return s;
        }
        try {
            save(id, s);
        } catch (DataAccessException e) {
            // 개인정보는 로그에 남기지 않습니다 (DB 오류의 상세 내용은 DbConfig에서 끔)
            log.error("기어 드롭 신청 저장 실패 id={}: {}", id, e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "신청을 저장하지 못했어요");
        }
        log.info("새 기어 드롭 신청 id={} course={}", id, req.courseId());
        return s;
    }

    private void save(UUID id, Submitted s) {
        GearDropRequest r = s.request();
        db.sql("""
                insert into gear_drop_requests (id, course_id, items, delivery_place, delivery_at, pickup_place, pickup_at,
                                                name, phone, consent, status, created_at)
                values (:id, :courseId, :items::jsonb, :deliveryPlace, :deliveryAt, :pickupPlace, :pickupAt,
                        :name, :phone, :consent, :status, :createdAt)""")
                .param("id", id).param("courseId", r.courseId()).param("items", MAPPER.writeValueAsString(r.items()))
                .param("deliveryPlace", r.deliveryPlace()).param("deliveryAt", kst(r.deliveryAt()))
                .param("pickupPlace", r.pickupPlace()).param("pickupAt", kst(r.pickupAt()))
                .param("name", r.name()).param("phone", r.phone()).param("consent", r.consent())
                .param("status", s.status()).param("createdAt", s.createdAt().atOffset(ZoneOffset.UTC)).update();
    }

    /** 화면의 시각은 한국 시각 */
    private static OffsetDateTime kst(LocalDateTime t) {
        return t.atZone(KST).toOffsetDateTime();
    }
}
