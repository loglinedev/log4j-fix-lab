package bootbench;

import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
@RestController
public class App {

    private static final Logger LOGGER = LogManager.getLogger("orders");

    public static void main(final String[] args) {
        SpringApplication.run(App.class, args);
    }

    @GetMapping("/order/{id}")
    public Map<String, Object> order(@PathVariable final long id) {
        ThreadContext.put("requestId", "r-" + id);
        try {
            LOGGER.info("order {} received", id);
            final Map<String, Object> body = new LinkedHashMap<>();
            for (int i = 0; i < 20; i++) {
                body.put("field" + i, "value-" + (id + i));
            }
            LOGGER.info("order {} validated with {} fields", id, body.size());
            LOGGER.info("order {} priced at {} for customer {}", id, 100 + id % 50, "alice");
            LOGGER.info("order {} stored", id);
            LOGGER.info("order {} done", id);
            return body;
        } finally {
            ThreadContext.remove("requestId");
        }
    }
}
