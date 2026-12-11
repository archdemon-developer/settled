package com.settled;

import com.settled.configuration.PostgresContainerTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresContainerTestConfiguration.class)
public class SettledApplicationTests {

    @Test
    public void contextLoads() {}
}
