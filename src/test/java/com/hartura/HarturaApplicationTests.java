package com.hartura;

import com.hartura.auth.ComponentScanProbe;
import com.hartura.list.ShoppingListVersionMigration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
		"spring.mongodb.uri=mongodb://127.0.0.1:27017/hartura-test",
		"spring.data.mongodb.auto-index-creation=false",
		"spring.data.redis.url=redis://127.0.0.1:6379",
		"hartura.auth.google-client-id=test-client-id",
		"hartura.auth.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
@ActiveProfiles("test")
class HarturaApplicationTests {

	@Autowired
	private ApplicationContext applicationContext;

	@MockitoBean
	private ShoppingListVersionMigration shoppingListVersionMigration;

	@Test
	void contextLoads() {
	}

	@Test
	void discoversComponentsInDomainPackages() {
		applicationContext.getBean(ComponentScanProbe.class);
	}

}
