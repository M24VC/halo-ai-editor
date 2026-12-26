package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class ServiceBeanConstructionTest {

    @Test
    void constructsParserWithoutRequiringAnObjectMapperBean() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(AiResponseParser.class);
            context.refresh();

            assertNotNull(context.getBean(AiResponseParser.class));
        }
    }
}
