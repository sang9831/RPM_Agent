package com.rpm.jejurun.agent.tools;

import com.rpm.jejurun.agent.tools.AgentTool;
import com.rpm.jejurun.config.properties.AppProperties;
import com.rpm.jejurun.config.properties.EstimateProperties;
import com.rpm.jejurun.course.domain.Course;
import com.rpm.jejurun.course.repository.CourseRepository;
import com.rpm.jejurun.course.util.GeoUtils;
import com.rpm.jejurun.course.util.PlaceNames;
import com.rpm.jejurun.course.util.RouteProfile;
import com.rpm.jejurun.weather.service.SunTimesService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * GPX 경로에서 원하는 거리만큼 구간을 자른다 (#17).
 *
 * <p>구간 고르기: 원하는 길이(왕복이면 절반)의 창을 경로 위에서 밀어 보며, 정방향·역방향 후보마다 비용을 매겨 가장 낮은 것을 고른다.
 * <ul>
 *   <li>출발 기준 위치가 있으면: 기준 위치 → 구간 출발점 직선거리(진입 거리)</li>
 *   <li>없으면: 코스 시작점부터 정방향 (예전과 같음)</li>
 *   <li>preferCoast면: (1 − 해안 비율) × coastWeightKm. 바다 구간을 위해 그만큼 더 멀리서 시작해도 됨</li>
 *   <li>역방향(올레 표식 반대)은 0.3km만큼 불리하게</li>
 *   <li>기준 위치가 있으면 출발점 150m 안에 화장실이 있는 곳을 0.2km만큼 유리하게 (#78)</li>
 * </ul>
 * 그래서 코스 끝 근처에서 출발하면 반대 방향으로 넓혀 거리를 채우고, 순환 코스(같은 곳을 두 번 지남)도 거리가 되는 쪽을 고른다.
 * 코스 전체보다 길면 줄이지 않고 전체를 주고 shortBy를 돌려준다.
 *
 * <p>예상 시간: (거리 × 페이스 + 오르막 100m당 8분) × 노면 배수(TRAIL·ROCKY 1.15), 범위 ±10%.
 * 출발 시각을 주면 일몰 전에 마칠 수 있게 느린 쪽(estMinutesMax) 기준으로 거리를 줄이고 이유를 돌려준다.
 */
@Component
public class CutRouteTool implements AgentTool {

    static final double REVERSE_PENALTY_KM = 0.3;
    static final double TOILET_BONUS_KM = 0.2;
    static final double TOILET_KM = 0.15;
    static final double ELE_THRESHOLD_M = 5.0;     // build_courses.py와 같은 오르막 계산 기준
    static final double MIN_KM = 1.0;
    static final double LENGTH_TOLERANCE_KM = 0.1;              // 일몰 때문에 줄여도 이보다 짧게는 만들지 않음

    private final CourseRepository courses;
    private final AppProperties props;
    private final EstimateProperties est;
    private final SunTimesService sunTimes;        // 없으면(테스트) 일몰 제한을 건너뜀

    @Autowired
    public CutRouteTool(CourseRepository courses, AppProperties props, EstimateProperties est, SunTimesService sunTimes) {
        this.courses = courses;
        this.props = props;
        this.est = est != null ? est : EstimateProperties.defaults();
        this.sunTimes = sunTimes;
    }

    public CutRouteTool(CourseRepository courses, AppProperties props) {
        this(courses, props, null, null);
    }

    @Override public String name() { return "cut_route"; }

    @Override public String description() {
        return "여러 코스의 GPX 경로에서 원하는 거리만큼 구간을 잘라 경로 좌표, 출발·도착 지점 이름, 거리, 예상 시간 범위, 오르막, 바다 가까운 비율(coastRatio)을 계산한다. "
                + "상위 코스들을 한 번에 넘긴다. 출발 위치를 주면 가까운 곳에서 시작하고 거리가 모자라면 반대 방향으로 넓힌다. "
                + "roundTrip이면 절반 거리에서 되돌아온다. preferCoast면 바다 가까운 구간을 고른다. "
                + "date와 startTime을 주면 일몰 전에 마치도록 거리를 줄이고 이유를 돌려준다.";
    }

    @Override public Map<String, Object> properties() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("courseIds", Map.of("type", "array", "items", Map.of("type", "string"), "description", "자를 코스 ID들"));
        p.put("distanceKm", AgentTool.prop("number", "원하는 거리 km (왕복이면 왕복 전체 거리)"));
        p.put("startLat", AgentTool.prop("number", "출발 기준 위도 (숙소·스테이션 등, 선택)"));
        p.put("startLng", AgentTool.prop("number", "출발 기준 경도 (선택)"));
        p.put("roundTrip", AgentTool.prop("boolean", "왕복 여부. 스테이션·숙소에서 출발하고 기어 드롭이 없으면 true"));
        p.put("preferCoast", AgentTool.prop("boolean", "바다를 보며 달리고 싶어 하면 true"));
        p.put("walk", AgentTool.prop("boolean", "걷기 요청이면 true (걷기 페이스로 계산)"));
        p.put("paceMinPerKm", AgentTool.prop("number", "사용자 페이스 분/km (모르면 생략)"));
        p.put("date", AgentTool.prop("string", "달리는 날 YYYY-MM-DD (일몰 제한용, 선택)"));
        p.put("startTime", AgentTool.prop("string", "출발 시각 HH:mm (일몰 제한용, 선택)"));
        return p;
    }

    @Override public List<String> required() { return List.of("courseIds", "distanceKm"); }

    @Override public Object execute(Map<String, Object> input) {
        double target = AgentTool.num(input, "distanceKm", 5.0);
        if (target <= 0) throw new IllegalArgumentException("distanceKm은 0보다 커야 해요: " + target);
        Double lat = AgentTool.num(input, "startLat", null);
        Double lng = AgentTool.num(input, "startLng", null);
        boolean roundTrip = AgentTool.bool(input, "roundTrip", false);
        boolean preferCoast = AgentTool.bool(input, "preferCoast", false);
        boolean walk = AgentTool.bool(input, "walk", false);
        Double paceIn = AgentTool.num(input, "paceMinPerKm", null);
        double pace = paceIn != null && paceIn > 0 ? paceIn : walk ? est.walkPaceMinPerKm() : props.defaultPaceMinPerKm();
        String date = AgentTool.str(input, "date", null);
        LocalTime startTime = parseTime(AgentTool.str(input, "startTime", null));
        double[] user = lat != null && lng != null ? new double[]{lat, lng} : null;

        Map<String, Object> segments = new LinkedHashMap<>();
        for (String id : AgentTool.strList(input, "courseIds")) {
            Optional<Course> oc = courses.findById(id);
            if (oc.isEmpty() || oc.get().route().size() < 2) continue;
            Course c = oc.get();
            Map<String, Object> seg = cut(c, target, user, roundTrip, preferCoast, pace);

            if (startTime != null && sunTimes != null) {
                double[] s = (double[]) seg.get("start");
                Map<String, Object> sun = sunTimes.sunTimes(date, s[0], s[1]);
                seg = applyDaylight(c, seg, sun, startTime, target, user, roundTrip, preferCoast, pace);
            }
            segments.put(id, seg);
        }
        return Map.of("segments", segments);
    }

    // ---------------------------------------------------------------- 구간 고르기

    record Window(int from, int to, boolean reverse, double cost) {}

    Map<String, Object> cut(Course c, double target, double[] user, boolean roundTrip, boolean preferCoast, double pace) {
        List<double[]> route = c.route();
        double[] cum = cumulativeKm(route);
        double total = cum[cum.length - 1];
        double oneWay = roundTrip ? target / 2 : target;

        Window w = oneWay >= total ? whole(route, user) : best(c, cum, oneWay, user, preferCoast);
        Map<String, Object> out = describe(c, cum, w, roundTrip, pace);
        if (user != null) {
            double[] s = (double[]) out.get("start");
            out.put("approachKm", round1(GeoUtils.haversineKm(user[0], user[1], s[0], s[1])));
        }
        double shortBy = target - (cum[w.to] - cum[w.from]) * (roundTrip ? 2 : 1);
        if (shortBy > 0.1) {
            out.put("shortBy", round1(shortBy));
            out.put("shortNote", "코스 전체가 원하는 거리보다 짧아요. 다른 코스와 이어 붙이는 기능은 없어요.");
        }
        return out;
    }

    /** 공유 링크·즐겨찾기로 다시 여는 구간 (#32). fromKm, toKm은 cut이 돌려준 값이고 가장 가까운 경로 점을 씀 */
    public Map<String, Object> segment(Course c, double fromKm, double toKm, boolean reverse, boolean roundTrip) {
        double[] cum = cumulativeKm(c.route());
        int from = nearest(cum, fromKm), to = nearest(cum, toKm);
        if (from >= to) throw new IllegalArgumentException("구간이 올바르지 않아요");
        return describe(c, cum, new Window(from, to, reverse, 0), roundTrip, props.defaultPaceMinPerKm());
    }

    private static int nearest(double[] cum, double km) {
        int best = 0;
        for (int i = 1; i < cum.length; i++) if (Math.abs(cum[i] - km) < Math.abs(cum[best] - km)) best = i;
        return best;
    }

    private Map<String, Object> describe(Course c, double[] cum, Window w, boolean roundTrip, double pace) {
        List<double[]> route = c.route();
        // 구간 점 인덱스 (진행 순서대로)
        List<Integer> idx = new ArrayList<>();
        if (w.reverse) for (int i = w.to; i >= w.from; i--) idx.add(i);
        else for (int i = w.from; i <= w.to; i++) idx.add(i);
        double oneWayKm = cum[w.to] - cum[w.from];
        List<double[]> outbound = idx.stream().map(route::get).toList();   // 왕복이면 반환점까지
        if (roundTrip) {
            List<Integer> back = new ArrayList<>(idx);
            Collections.reverse(back);
            idx.addAll(back.subList(1, back.size()));
        }

        List<double[]> seg = idx.stream().map(route::get).toList();
        double km = roundTrip ? oneWayKm * 2 : oneWayKm;
        double rounded = Math.round(km * 10) / 10.0;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("distanceKm", rounded);
        out.put("roundTrip", roundTrip);
        out.put("direction", w.reverse ? "REVERSE" : "FORWARD");
        if (w.reverse) out.put("directionNote", "올레·둘레길 표식과 반대 방향으로 달려요. 갈림길에서 표식을 마주 보며 확인해 주세요.");
        out.put("fromKm", round1(cum[w.from]));   // 코스 시작점부터 잰 구간 위치 (GPX 기준)
        out.put("toKm", round1(cum[w.to]));
        putNames(out, c, outbound, roundTrip);
        Double coast = coastRatio(c, cum, w.from, w.to);
        if (coast != null) out.put("coastRatio", Math.round(coast * 100) / 100.0);
        Integer gain = c.routeEle() != null ? (int) Math.round(elevationGain(idx.stream().map(c.routeEle()::get).toList())) : null;
        if (gain != null) out.put("climbM", gain);
        out.putAll(estimate(rounded, gain, c.tags() != null ? c.tags().surface() : null, pace));
        out.put("start", seg.get(0));
        out.put("end", seg.get(seg.size() - 1));
        out.put("route", seg);
        return out;
    }

    /** 원하는 거리가 코스 전체 이상: 전체를 쓰되 기준 위치에 가까운 끝에서 시작 */
    private static Window whole(List<double[]> route, double[] user) {
        int last = route.size() - 1;
        if (user == null) return new Window(0, last, false, 0);
        double toStart = GeoUtils.haversineKm(user[0], user[1], route.get(0)[0], route.get(0)[1]);
        double toEnd = GeoUtils.haversineKm(user[0], user[1], route.get(last)[0], route.get(last)[1]);
        return new Window(0, last, toEnd + REVERSE_PENALTY_KM < toStart, 0);
    }

    private Window best(Course c, double[] cum, double oneWay, double[] user, boolean preferCoast) {
        List<double[]> route = c.route();
        double total = cum[cum.length - 1];
        Window best = null;
        int j = 0;
        for (int i = 0; i < route.size(); i++) {
            while (j < route.size() - 1 && cum[j] - cum[i] < oneWay) j++;
            if (cum[j] - cum[i] < oneWay - 1e-9) break;   // 여기부터는 길이가 모자람
            // 원하는 길이에 처음 닿는 점까지 (스테이션 startRoutes도 같은 기준으로 미리 계산돼 있음)
            int end = j;
            double coastCost = 0;
            if (preferCoast) {
                Double r = coastRatio(c, cum, i, end);
                if (r != null) coastCost = (1 - r) * est.coastWeightKm();
            }
            for (boolean reverse : new boolean[]{false, true}) {
                double[] s = route.get(reverse ? end : i);
                double approach = user != null
                        ? GeoUtils.haversineKm(user[0], user[1], s[0], s[1])
                        // 위치가 없으면 코스 시작점에서 정방향이 기본 (풍경 조건이 있을 때만 다른 곳으로)
                        : (reverse ? total - cum[end] : cum[i]) * 0.01;
                double cost = approach + coastCost + (reverse ? REVERSE_PENALTY_KM : 0)
                        - (user != null && toiletKm(c, s) <= TOILET_KM ? TOILET_BONUS_KM : 0);
                if (best == null || cost < best.cost - 1e-9) best = new Window(i, end, reverse, cost);
            }
        }
        return best != null ? best : whole(route, user);
    }

    /** 출발·도착(왕복이면 반환점) 이름과 구간 라벨. 500m 안에 이름 있는 곳이 없으면 그 값은 빠짐 (#78) */
    private static void putNames(Map<String, Object> out, Course c, List<double[]> outbound, boolean roundTrip) {
        double[] first = outbound.get(0), last = outbound.get(outbound.size() - 1);
        String from = PlaceNames.of(c, first), to = PlaceNames.of(c, last);
        if (from != null) out.put("startName", from);
        if (to != null) out.put(roundTrip ? "turnName" : "endName", to);
        if (from != null) out.put("label", to == null || from.equals(to) ? from + " 출발" : from + (roundTrip ? " ↔ " : " → ") + to);
        List<String> via = PlaceNames.along(c, outbound);
        if (!via.isEmpty()) out.put("waypoints", via);
        double toilet = toiletKm(c, first);
        if (toilet <= TOILET_KM) out.put("startToiletM", Math.round(toilet * 1000));
    }

    private static double toiletKm(Course c, double[] p) {
        if (c.toilets() == null) return Double.MAX_VALUE;
        return c.toilets().stream().mapToDouble(t -> GeoUtils.haversineKm(p[0], p[1], t[0], t[1])).min().orElse(Double.MAX_VALUE);
    }

    static double[] cumulativeKm(List<double[]> route) {
        return RouteProfile.cumulativeKm(route);
    }

    /** from~to 구간 길이 중 해안선 coastNearM 안을 지나는 비율. 데이터 없으면 null */
    Double coastRatio(Course c, double[] cum, int from, int to) {
        return RouteProfile.coastRatio(c, cum, from, to, est.coastNearM());
    }

    /** build_courses.py elevation_gain과 같은 방식: 기준점보다 5m 이상 오르면 더하고, 5m 이상 내려가면 기준점을 낮춤 */
    static double elevationGain(List<Integer> ele) {
        if (ele.isEmpty()) return 0;
        double gain = 0, ref = ele.get(0);
        for (int e : ele.subList(1, ele.size())) {
            if (e - ref >= ELE_THRESHOLD_M) { gain += e - ref; ref = e; }
            else if (ref - e >= ELE_THRESHOLD_M) ref = e;
        }
        return gain;
    }

    // ---------------------------------------------------------------- 예상 시간

    Map<String, Object> estimate(double km, Integer climbM, String surface, double pace) {
        double climbMin = climbM != null ? climbM / 100.0 * est.minutesPer100mClimb() : 0;
        double factor = "TRAIL".equals(surface) || "ROCKY".equals(surface) ? est.roughSurfaceFactor() : 1.0;
        double minutes = (km * pace + climbMin) * factor;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("estMinutes", Math.round(minutes));
        out.put("estMinutesMin", Math.round(minutes * (1 - est.rangeRatio())));
        out.put("estMinutesMax", Math.round(minutes * (1 + est.rangeRatio())));
        Map<String, Object> basis = new LinkedHashMap<>();
        basis.put("paceMinPerKm", pace);
        basis.put("climbMinutes", Math.round(climbMin));
        basis.put("surfaceFactor", factor);
        out.put("estimateBasis", basis);
        out.put("paceMinPerKm", pace);
        return out;
    }

    // ---------------------------------------------------------------- 일출·일몰

    Map<String, Object> applyDaylight(Course c, Map<String, Object> seg, Map<String, Object> sun, LocalTime start,
                                      double target, double[] user, boolean roundTrip, boolean preferCoast, double pace) {
        LocalTime sunrise = parseTime(String.valueOf(sun.get("sunrise")));
        LocalTime sunset = parseTime(String.valueOf(sun.get("sunset")));
        if (sunrise == null || sunset == null) return seg;

        Map<String, Object> daylight = new LinkedHashMap<>();
        daylight.put("sunrise", sun.get("sunrise"));
        daylight.put("sunset", sun.get("sunset"));
        if (start.isBefore(sunrise)) {
            daylight.put("beforeSunrise", true);
            daylight.put("note", "해 뜨기 전 출발이에요. 일출(" + sun.get("sunrise") + ") 뒤로 출발 시간을 정해 주세요.");
        }
        long available = java.time.Duration.between(start, sunset).toMinutes();
        if (available <= 0) {
            daylight.put("afterSunset", true);
            daylight.put("note", "일몰(" + sun.get("sunset") + ") 뒤 출발이라 추천하지 않아요. 해가 있을 때 출발해 주세요.");
            seg.put("daylight", daylight);
            return seg;
        }
        daylight.put("minutesUntilSunset", available);

        long max = ((Number) seg.get("estMinutesMax")).longValue();
        if (max > available) {
            double km = (double) seg.get("distanceKm");
            double perKm = max / km;                         // 느린 쪽 기준 분/km (오르막·노면 포함)
            double limitKm = Math.floor(available / perKm * 2) / 2;   // 0.5km 단위로 내림
            if (limitKm >= MIN_KM) {
                Map<String, Object> shorter = cut(c, limitKm, user, roundTrip, preferCoast, pace);
                shorter.put("sunsetLimit", Map.of(
                        "requestedKm", target,
                        "maxKm", limitKm,
                        "reason", "일몰(" + sun.get("sunset") + ") 전에 마치도록 " + target + "km를 " + limitKm + "km로 줄였어요."));
                shorter.put("daylight", daylight);
                return shorter;
            }
            daylight.put("note", "일몰(" + sun.get("sunset") + ")까지 " + available + "분뿐이라 이 거리를 마치기 어려워요. 출발을 앞당겨 주세요.");
        }
        seg.put("daylight", daylight);
        return seg;
    }

    static LocalTime parseTime(String s) {
        if (s == null || s.isBlank() || "null".equals(s)) return null;
        try {
            return LocalTime.parse(s.trim().length() == 4 ? "0" + s.trim() : s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
