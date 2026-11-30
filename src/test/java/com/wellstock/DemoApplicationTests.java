package com.wellstock;

import com.wellstock.auth.ComponentScanProbe;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

@SpringBootTest
class DemoApplicationTests {

	@Autowired
	private ApplicationContext applicationContext;

	@Test
	void contextLoads() {
	}

	@Test
	void discoversComponentsInDomainPackages() {
		applicationContext.getBean(ComponentScanProbe.class);
	}

}
