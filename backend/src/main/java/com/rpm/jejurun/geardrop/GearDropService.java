package com.rpm.jejurun.geardrop;

import com.rpm.jejurun.course.Course;
import com.rpm.jejurun.course.CourseRepository;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.GearItem;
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

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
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

    /** number는 러너가 조회할 때 쓰는 신청번호 (id 앞 8자리) */
    public record Submitted(String id, String number, String status, Instant createdAt, GearDropRequest request, String contact) {}

    public enum Status { REQUESTED, CONFIRMED, CANCELED }

    /** 저장된 신청. 시각은 한국 시각, items는 "로드 러닝화 · 250mm"처럼 읽을 수 있는 글 */
    public record Saved(UUID id, Status status, LocalDateTime createdAt, String courseName, List<String> items,
                        String deliveryPlace, LocalDateTime deliveryAt, String pickupPlace, LocalDateTime pickupAt,
                        String name, String phone) {}

    /** 러너에게 보여 주는 신청 (#94). 이름과 연락처는 돌려주지 않음 */
    public record Found(Status status, LocalDateTime createdAt, String courseName, List<String> items,
                        String deliveryPlace, LocalDateTime deliveryAt, String pickupPlace, LocalDateTime pickupAt,
                        String contact) {}

    /** 로그인한 사람의 신청 (#122). 신청번호를 함께 돌려주고, 이름과 연락처는 돌려주지 않음 */
    public record Mine(String number, Status status, LocalDateTime createdAt, String courseName, List<String> items,
                       String deliveryPlace, LocalDateTime deliveryAt, String pickupPlace, LocalDateTime pickupAt) {}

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

    /** userId: 신청한 사람의 Supabase 사용자 id (#122). 로그인해야 신청할 수 있음 */
    public Submitted submit(GearDropRequest req, UUID userId) {
        if (!courses.exists(req.courseId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "알 수 없는 코스예요");
        }
        if (!req.items().stream().allMatch(i -> rpm.gearCatalog().stream().anyMatch(g -> g.id().equals(i.gearId())))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "알 수 없는 장비예요");
        }
        UUID id = UUID.randomUUID();
        Submitted s = new Submitted(id.toString(), id.toString().substring(0, 8).toUpperCase(), "REQUESTED", Instant.now(), req, rpm.contact());
        if (db == null) {
            log.warn("DB 설정이 없어 신청을 저장하지 않았습니다 id={}", id);
            return s;
        }
        try {
            save(id, s, userId);
        } catch (DataAccessException e) {
            // 개인정보는 로그에 남기지 않습니다 (DB 오류의 상세 내용은 DbConfig에서 끔)
            log.error("기어 드롭 신청 저장 실패 id={}: {}", id, e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "신청을 저장하지 못했어요");
        }
        log.info("새 기어 드롭 신청 id={} course={}", id, req.courseId());
        return s;
    }

    /** 최근 신청부터 */
    public List<Saved> findAll() {
        return requireDb().sql("select * from gear_drop_requests order by created_at desc").query(this::saved).list();
    }

    /** 신청번호와 연락처가 모두 맞는 신청 (#94). 무엇이 틀렸는지 알려주지 않음. 대소문자, 띄어쓰기, 하이픈은 달라도 됨 */
    public Found find(String number, String phone) {
        try {
            return requireDb().sql("""
                            select * from gear_drop_requests
                            where left(id::text, 8) = :number and regexp_replace(phone, '[^0-9]', '', 'g') = :phone
                              and :phone <> ''""")
                    .param("number", number.replaceAll("[\\s-]", "").toLowerCase()).param("phone", phone.replaceAll("[^0-9]", ""))
                    .query(this::saved).list().stream().findFirst()
                    .map(s -> new Found(s.status(), s.createdAt(), s.courseName(), s.items(), s.deliveryPlace(), s.deliveryAt(),
                            s.pickupPlace(), s.pickupAt(), rpm.contact()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "맞는 신청이 없어요"));
        } catch (DataAccessException e) {
            log.error("기어 드롭 신청 조회 실패: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "신청을 조회하지 못했어요");
        }
    }

    /** 그 사람이 로그인해서 낸 신청, 최근 것부터 (#122) */
    public List<Mine> findMine(UUID userId) {
        try {
            return requireDb().sql("select * from gear_drop_requests where user_id = :userId order by created_at desc")
                    .param("userId", userId).query(this::saved).list().stream()
                    .map(s -> new Mine(s.id().toString().substring(0, 8).toUpperCase(), s.status(), s.createdAt(), s.courseName(),
                            s.items(), s.deliveryPlace(), s.deliveryAt(), s.pickupPlace(), s.pickupAt()))
                    .toList();
        } catch (DataAccessException e) {
            log.error("내 기어 드롭 신청 조회 실패: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "신청을 조회하지 못했어요");
        }
    }

    public void changeStatus(UUID id, Status status) {
        int changed = requireDb().sql("update gear_drop_requests set status = :status where id = :id")
                .param("status", status.name()).param("id", id).update();
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "없는 신청이에요");
        log.info("기어 드롭 신청 상태 변경 id={} status={}", id, status);
    }

    public void delete(List<UUID> ids) {
        int deleted = requireDb().sql("delete from gear_drop_requests where id in (:ids)").param("ids", ids).update();
        log.info("기어 드롭 신청 {}건 삭제", deleted);
    }

    private JdbcClient requireDb() {
        if (db == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DB 설정이 없어요");
        return db;
    }

    private Saved saved(ResultSet rs, int rowNum) throws SQLException {
        return new Saved(
                rs.getObject("id", UUID.class), Status.valueOf(rs.getString("status")), local(rs, "created_at"),
                courses.findById(rs.getString("course_id")).map(Course::name).orElse(rs.getString("course_id")),
                Arrays.stream(MAPPER.readValue(rs.getString("items"), GearDropRequest.Item[].class)).map(this::label).toList(),
                rs.getString("delivery_place"), local(rs, "delivery_at"), rs.getString("pickup_place"), local(rs, "pickup_at"),
                rs.getString("name"), rs.getString("phone"));
    }

    private String label(GearDropRequest.Item item) {
        GearItem gear = rpm.gearCatalog().stream().filter(g -> g.id().equals(item.gearId())).findFirst().orElse(null);
        if (gear == null) return item.gearId();
        if (gear.sizes() == null) return gear.name();
        return gear.name() + " · " + (item.size() != null ? item.size() : "사이즈 현장 확인");
    }

    private static LocalDateTime local(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).atZoneSameInstant(KST).toLocalDateTime();
    }

    private void save(UUID id, Submitted s, UUID userId) {
        GearDropRequest r = s.request();
        db.sql("""
                insert into gear_drop_requests (id, course_id, items, delivery_place, delivery_at, pickup_place, pickup_at,
                                                name, phone, consent, status, created_at, user_id)
                values (:id, :courseId, :items::jsonb, :deliveryPlace, :deliveryAt, :pickupPlace, :pickupAt,
                        :name, :phone, :consent, :status, :createdAt, :userId)""")
                .param("id", id).param("courseId", r.courseId()).param("items", MAPPER.writeValueAsString(r.items()))
                .param("deliveryPlace", r.deliveryPlace()).param("deliveryAt", kst(r.deliveryAt()))
                .param("pickupPlace", r.pickupPlace()).param("pickupAt", kst(r.pickupAt()))
                .param("name", r.name()).param("phone", r.phone()).param("consent", r.consent())
                .param("status", s.status()).param("createdAt", s.createdAt().atOffset(ZoneOffset.UTC))
                .param("userId", userId).update();
    }

    /** 화면의 시각은 한국 시각 */
    private static OffsetDateTime kst(LocalDateTime t) {
        return t.atZone(KST).toOffsetDateTime();
    }
}
