package com.hartura;

import com.hartura.auth.ComponentScanProbe;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

@SpringBootTest
class HarturaApplicationTests {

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
