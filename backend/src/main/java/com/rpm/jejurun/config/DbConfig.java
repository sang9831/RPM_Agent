package com.rpm.jejurun.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;

/** Supabase(PostgreSQL + PostGIS) 접속 (#33). SUPABASE_DB_URL이 없으면 DB 없이 파일로 동작합니다. */
@Configuration
@ConditionalOnExpression("!'${app.db.url:}'.isBlank()")
public class DbConfig {

    @Bean
    public HikariDataSource dataSource(@Value("${app.db.url}") String url, @Value("${app.db.user:}") String user,
                                       @Value("${app.db.password:}") String password) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(url);
        ds.setUsername(user);
        ds.setPassword(password);
        ds.setMaximumPoolSize(3);               // 무료 플랜 연결 수가 적고, 배포 때 blue·green이 같이 뜸
        ds.setInitializationFailTimeout(-1);    // DB가 꺼져 있어도 서버는 뜨게 (코스는 파일로)
        ds.setConnectionTimeout(5_000);
        ds.addDataSourceProperty("socketTimeout", "10");
        ds.addDataSourceProperty("logServerErrorDetail", "false");   // 오류 메시지에 신청자 이름·연락처가 섞이지 않게 (#34)
        return ds;
    }

    @Bean
    public JdbcClient jdbcClient(DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }
}
