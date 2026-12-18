package com.rpm.jejurun.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 사용자 역할 (#122). profiles 테이블(db/auth.sql)의 role이 admin이면 관리자.
 * DB 설정이 없거나 조회에 실패하면 관리자가 아닌 것으로 봄.
 */
@Service
public class UserRoles {

    private static final Logger log = LoggerFactory.getLogger(UserRoles.class);

    private final JdbcClient db;    // DB 설정이 없으면 null

    public UserRoles(ObjectProvider<JdbcClient> db) {
        this.db = db.getIfAvailable();
    }

    public boolean isAdmin(String userId) {
        if (db == null || userId == null) return false;
        try {
            return db.sql("select role from profiles where id = :id").param("id", UUID.fromString(userId))
                    .query(String.class).optional().map("admin"::equals).orElse(false);
        } catch (DataAccessException | IllegalArgumentException e) {
            log.warn("역할을 확인하지 못했습니다: {}", e.getMessage());
            return false;
        }
    }
}
