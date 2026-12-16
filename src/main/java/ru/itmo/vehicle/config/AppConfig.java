package ru.itmo.vehicle.config;

import org.apache.commons.dbcp2.BasicDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import javax.validation.Validation;
import javax.validation.Validator;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Properties;

@Configuration
@EnableTransactionManagement
@EnableAspectJAutoProxy(proxyTargetClass = true)
@EnableScheduling
@ComponentScan("ru.itmo.vehicle")
public class AppConfig {
    @Bean(destroyMethod = "close")
    public BasicDataSource dataSource(@Value("${app.database.url}") String url,
                                      @Value("${app.database.user}") String user,
                                      @Value("${app.database.password}") String password,
                                      @Value("${app.database.pool.initial-size:2}") int initialSize,
                                      @Value("${app.database.pool.max-total:10}") int maxTotal,
                                      @Value("${app.database.pool.max-idle:5}") int maxIdle,
                                      @Value("${app.database.pool.min-idle:2}") int minIdle,
                                      @Value("${app.database.pool.max-wait-millis:10000}") long maxWait) {
        BasicDataSource ds = new BasicDataSource();
        ds.setDriverClassName("org.postgresql.Driver"); ds.setUrl(url); ds.setUsername(user); ds.setPassword(password);
        ds.setInitialSize(initialSize); ds.setMaxTotal(maxTotal); ds.setMaxIdle(maxIdle); ds.setMinIdle(minIdle);
        ds.setMaxWaitMillis(maxWait); ds.setTestOnBorrow(true); ds.setValidationQuery("SELECT 1");
        return ds;
    }

    @Bean
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource,
            @Value("${app.database.ddl-generation:create-or-extend-tables}") String ddl) {
        LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
        emf.setPersistenceUnitName("vehiclePU"); emf.setDataSource(dataSource);
        emf.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        Properties p = new Properties();
        p.put("hibernate.hbm2ddl.auto", ddl.equals("create-or-extend-tables") ? "update" : ddl);
        p.put("hibernate.dialect", "org.hibernate.dialect.PostgreSQL95Dialect");
        p.put("hibernate.cache.use_second_level_cache", "true");
        p.put("hibernate.cache.use_query_cache", "false");
        p.put("hibernate.cache.region.factory_class", "org.infinispan.hibernate.cache.v53.InfinispanRegionFactory");
        p.put("hibernate.cache.infinispan.cfg", "infinispan.xml");
        p.put("hibernate.generate_statistics", "true");
        emf.setJpaProperties(p); return emf;
    }

    @Bean public PlatformTransactionManager transactionManager(EntityManagerFactory emf) {
        JpaTransactionManager tm = new JpaTransactionManager(); tm.setEntityManagerFactory(emf); return tm;
    }
    @Bean public Validator validator() { return Validation.buildDefaultValidatorFactory().getValidator(); }
    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
}
