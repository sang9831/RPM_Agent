package com.rpm.jejurun.geardrop;

import com.rpm.jejurun.rpm.RpmDataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 기어 드롭 신청 요청 저장 + RPM 담당자 알림.
 * 신청 버튼은 예약 확정이 아니라 신청 요청이며, RPM이 확인해야 확정됩니다.
 * TODO: Supabase gear_drop_requests 테이블 저장, 알림 채널(이메일/웹훅)은 RPM과 합의 후 구현
 */
@Service
public class GearDropService {

    private static final Logger log = LoggerFactory.getLogger(GearDropService.class);

    public record Submitted(String id, String status, Instant createdAt, GearDropRequest request, String contact) {}

    private final Map<String, Submitted> store = new ConcurrentHashMap<>();
    private final RpmDataRepository rpm;

    public GearDropService(RpmDataRepository rpm) {
        this.rpm = rpm;
    }

    public Submitted submit(GearDropRequest req) {
        String id = UUID.randomUUID().toString();
        Submitted s = new Submitted(id, "REQUESTED", Instant.now(), req, rpm.contact());
        store.put(id, s);
        notifyRpm(s);
        return s;
    }

    private void notifyRpm(Submitted s) {
        // 개인정보는 로그에 남기지 않습니다.
        log.info("새 기어 드롭 신청 id={} course={}", s.id(), s.request().courseId());
    }
}
