package com.padaria.pixprint;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "pix.gateway=mock")
@ActiveProfiles("dev")
class PixprintApplicationTests {

	@Test
	void contextLoads() {
	}

}
