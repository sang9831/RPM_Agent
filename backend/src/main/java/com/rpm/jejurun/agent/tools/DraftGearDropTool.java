package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.config.properties.EstimateProperties;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.course.util.GeoUtils;
import com.rpm.jejurun.course.util.PlaceNames;
import com.rpm.jejurun.rpm.RpmDataRepository;
import com.rpm.jejurun.rpm.RpmDataRepository.Station;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 기어 드롭 전달·회수 장소와 시간 초안 (#18). 신청은 하지 않습니다 (사용자가 확인 후 버튼으로).
 *
 * <ul>
 *   <li>장소: cut_route 구간의 출발·도착 좌표 기준. 코스 시작·종료 지점이나 스테이션 바로 근처면 그 이름,
 *       아니면 "곽지해수욕장 근처 (위도, 경도)"나 "경로 위 지점 (위도, 경도)"로 쓰고 확인을 요청</li>
 *   <li>전달 시간: 숙소·스테이션에서 받으면 출발 시각, 구간 출발점에서 받으면 거기까지 걸어간 시각</li>
 *   <li>회수 시간: 출발 + 진입 이동 + 러닝(느린 쪽) + (왕복이고 숙소·스테이션에서 받았으면 돌아가는 이동) + 여유 30분</li>
 * </ul>
 */
@Component
public class DraftGearDropTool implements AgentTool {

    static final int BUFFER_MINUTES = 30;
    static final double SAME_PLACE_KM = 0.1;      // 이 안이면 코스 시작·종료 지점, 스테이션과 같은 곳으로 봄
    static final double WALK_APPROACH_KM = 3.0;   // 이보다 멀면 걸어서 진입하지 않는다고 봄 (search_courses의 가까움 기준과 같음)

    private final CourseRepository courses;
    private final RpmDataRepository rpm;
    private final EstimateProperties est;

    public DraftGearDropTool(CourseRepository courses, RpmDataRepository rpm, EstimateProperties est) {
        this.courses = courses;
        this.rpm = rpm;
        this.est = est;
    }

    @Override public String name() { return "draft_gear_drop"; }

    @Override public String description() {
        return "기어 드롭 전달·회수 장소와 시간 초안을 만든다. 신청은 하지 않는다. 먼저 cut_route로 구간을 자르고 그 결과(start, end, roundTrip, approachKm, estMinutesMax)를 그대로 넘긴다. "
                + "좌표를 빼면 코스 전체의 시작·종료 지점으로 만든다. deliveryOptions가 오면 숙소와 구간 출발점 중 어디서 받을지 사용자에게 묻는다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseId", AgentTool.prop("string", "코스 ID"));
        p.put("startTime", AgentTool.prop("string", "출발 시각 ISO-8601 (예: 2026-12-16T07:00). 숙소에서 걸어가면 숙소를 나서는 시각"));
        p.put("runMinutes", AgentTool.prop("number", "예상 러닝 시간(분). cut_route의 estMinutesMax(느린 쪽)"));
        p.put("startLat", AgentTool.prop("number", "구간 출발점 위도 (cut_route start[0])"));
        p.put("startLng", AgentTool.prop("number", "구간 출발점 경도 (cut_route start[1])"));
        p.put("endLat", AgentTool.prop("number", "구간 도착점 위도 (cut_route end[0])"));
        p.put("endLng", AgentTool.prop("number", "구간 도착점 경도 (cut_route end[1])"));
        p.put("roundTrip", AgentTool.prop("boolean", "왕복 구간이면 true (cut_route roundTrip)"));
        p.put("approachKm", AgentTool.prop("number", "숙소에서 구간 출발점까지 거리 (cut_route approachKm)"));
        p.put("lodgingName", AgentTool.prop("string", "숙소 이름. 사용자가 숙소에서 출발한다고 했을 때만"));
        p.put("deliverTo", AgentTool.enumProp("장비를 받을 곳. 사용자가 고르지 않았으면 생략 (구간 출발점)", "SEGMENT_START", "LODGING", "STATION"));
        p.put("deliveryPlace", AgentTool.prop("string", "전달 장소. 사용자가 직접 말한 장소가 있을 때만"));
        p.put("pickupPlace", AgentTool.prop("string", "회수 장소. 사용자가 직접 말한 장소가 있을 때만"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseId", "startTime", "runMinutes"); }

    private record Spot(String name, boolean known) {}

    private record Plan(String deliveryPlace, LocalDateTime deliveryAt, String pickupPlace, LocalDateTime pickupAt) {
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("deliveryPlace", deliveryPlace);
            m.put("deliveryAt", deliveryAt.toString());
            m.put("pickupPlace", pickupPlace);
            m.put("pickupAt", pickupAt.toString());
            return m;
        }
    }

    @Override public Object execute(Map<String, Object> input) {
        String courseId = AgentTool.str(input, "courseId", "");
        Course c = courses.findById(courseId).orElseThrow(() -> new IllegalArgumentException("알 수 없는 코스예요: " + courseId));
        LocalDateTime leave = LocalDateTime.parse(AgentTool.str(input, "startTime", null));
        long run = Math.round(AgentTool.num(input, "runMinutes", 60.0));
        boolean roundTrip = AgentTool.bool(input, "roundTrip", false);
        String lodging = AgentTool.str(input, "lodgingName", null);
        String deliverTo = AgentTool.str(input, "deliverTo", "SEGMENT_START");

        double[] start = point(input, "startLat", "startLng");
        double[] end = point(input, "endLat", "endLng");
        Spot from = start == null ? new Spot(c.start().name(), true) : spot(c, start);
        Spot to = roundTrip ? from : end == null ? new Spot(c.end().name(), true) : spot(c, end);

        List<String> confirm = new ArrayList<>();
        double approachKm = AgentTool.num(input, "approachKm", 0.0);
        Spot base = null;   // 구간 출발점이 아니라 여기서 장비를 받음
        if ("STATION".equals(deliverTo)) {
            double[] s = start != null ? start : new double[]{c.start().lat(), c.start().lng()};
            Station station = rpm.stations().stream()
                    .min(Comparator.comparingDouble(st -> GeoUtils.haversineKm(s[0], s[1], st.lat(), st.lng()))).orElseThrow();
            base = new Spot(station.name(), true);
            approachKm = GeoUtils.haversineKm(s[0], s[1], station.lat(), station.lng());
        } else if ("LODGING".equals(deliverTo)) {
            base = lodging != null ? new Spot(lodging, true) : new Spot("숙소 (이름 확인 필요)", false);
        }

        long walk = 0;
        if (approachKm <= WALK_APPROACH_KM) {
            walk = (long) Math.ceil(approachKm * est.walkPaceMinPerKm());
        } else {
            confirm.add("출발 위치에서 구간 출발점까지 멀어서 이동 시간은 시간 계산에 넣지 못했어요. 전달·회수 시간을 확인해 주세요.");
        }

        Plan plan = base != null ? fromBase(base, to, leave, walk, run, roundTrip) : fromSegment(from, to, leave, walk, run);
        String delivery = AgentTool.str(input, "deliveryPlace", null);
        String pickup = AgentTool.str(input, "pickupPlace", null);
        // 왕복이면 받은 곳에서 회수하므로 전달 장소만 바꿔도 회수 장소가 따라감
        String pickupPlace = pickup != null ? pickup : roundTrip && delivery != null ? delivery : plan.pickupPlace();
        plan = new Plan(delivery != null ? delivery : plan.deliveryPlace(), plan.deliveryAt(), pickupPlace, plan.pickupAt());

        Spot deliverySpot = base != null ? base : from;
        Spot pickupSpot = roundTrip ? deliverySpot : to;
        if (delivery == null && !deliverySpot.known()) confirm.add("전달 장소의 정확한 위치를 확인해 주세요.");
        if (pickup == null && !(roundTrip && delivery != null) && !pickupSpot.known()) confirm.add("회수 장소의 정확한 위치를 확인해 주세요.");

        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("courseId", c.id());
        draft.putAll(plan.toMap());
        if (!confirm.isEmpty()) draft.put("confirm", confirm);
        // 숙소에서 걸어서 진입하고 아직 고르지 않았으면 두 곳을 선택지로 (설문: 숙소 40%, 코스 출발점 40%)
        if (lodging != null && walk > 0 && delivery == null && !input.containsKey("deliverTo")) {
            draft.put("deliveryOptions", List.of(
                    option("SEGMENT_START", plan),
                    option("LODGING", fromBase(new Spot(lodging, true), to, leave, walk, run, roundTrip))));
        }
        draft.put("status", "DRAFT");
        draft.put("notice", "신청 요청이며, RPM 확인 후 확정됩니다. (시연용 예시 데이터)");
        return draft;
    }

    /** 구간 출발점에서 받기: 걸어서 도착한 시각에 받고 바로 달림 */
    private static Plan fromSegment(Spot from, Spot to, LocalDateTime leave, long walk, long run) {
        return new Plan(from.name(), leave.plusMinutes(walk), to.name(), leave.plusMinutes(walk + run + BUFFER_MINUTES));
    }

    /** 숙소·스테이션에서 받기: 나서는 시각에 받고, 왕복이면 거기까지 돌아와 돌려줌 */
    private static Plan fromBase(Spot base, Spot to, LocalDateTime leave, long walk, long run, boolean roundTrip) {
        long back = roundTrip ? walk : 0;
        return new Plan(base.name(), leave, roundTrip ? base.name() : to.name(), leave.plusMinutes(walk + run + back + BUFFER_MINUTES));
    }

    private static Map<String, Object> option(String deliverTo, Plan plan) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("deliverTo", deliverTo);
        m.putAll(plan.toMap());
        return m;
    }

    private Spot spot(Course c, double[] p) {
        for (Course.Place place : List.of(c.start(), c.end())) {
            if (GeoUtils.haversineKm(p[0], p[1], place.lat(), place.lng()) <= SAME_PLACE_KM) return new Spot(place.name(), true);
        }
        for (Station s : rpm.stations()) {
            if (GeoUtils.haversineKm(p[0], p[1], s.lat(), s.lng()) <= SAME_PLACE_KM) return new Spot(s.name() + " 근처", true);
        }
        String name = PlaceNames.of(c, p);
        return new Spot(String.format(Locale.ROOT, "%s (%.5f, %.5f)", name != null ? name : "경로 위 지점", p[0], p[1]), false);
    }

    private static double[] point(Map<String, Object> input, String latKey, String lngKey) {
        Double lat = AgentTool.num(input, latKey, null);
        Double lng = AgentTool.num(input, lngKey, null);
        return lat != null && lng != null ? new double[]{lat, lng} : null;
    }
}
