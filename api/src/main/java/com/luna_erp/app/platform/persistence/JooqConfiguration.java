package com.luna_erp.app.platform.persistence;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;

import javax.sql.DataSource;

@Configuration
@ConditionalOnBean(DataSource.class)
public class JooqConfiguration {

    /**
     * The control-plane context. Named so tenant routing can add its own
     * {@code @Primary} routed context without this one ever being shadowed
     * for the registry, which must always talk to the control database.
     */
    @Bean("controlDslContext")
    DSLContext dslContext(DataSource dataSource) {
        return DSL.using(new TransactionAwareDataSourceProxy(dataSource), SQLDialect.POSTGRES);
    }
}
