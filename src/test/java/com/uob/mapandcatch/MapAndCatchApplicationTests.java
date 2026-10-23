package com.uob.mapandcatch;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:mapandcatch;DB_CLOSE_DELAY=-1",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "mapandcatch.jwt.secret=01234567890123456789012345678901"
        })
class MapAndCatchApplicationTests {

    @Test
    void contextLoads() {}
}
