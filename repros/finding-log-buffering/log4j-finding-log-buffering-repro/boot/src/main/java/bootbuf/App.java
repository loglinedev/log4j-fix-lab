package bootbuf;

import jakarta.servlet.Filter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import probe.RequestBufferAppender;

@SpringBootApplication
@RestController
public class App {

    private static final Logger LOGGER = LogManager.getLogger("orders");
    private final AtomicLong counter = new AtomicLong();

    public static void main(final String[] args) {
        SpringApplication.run(App.class, args);
    }

    @Bean
    public Filter requestBufferFilter() {
        return (request, response, chain) -> {
            try {
                chain.doFilter(request, response);
            } finally {
                RequestBufferAppender.endRequest();
                ThreadContext.remove("requestId");
            }
        };
    }

    @GetMapping("/order")
    public ResponseEntity<Map<String, Object>> order() {
        final long id = counter.getAndIncrement();
        ThreadContext.put("requestId", "r-" + id);
        LOGGER.info("order {} received", id);
        final Map<String, Object> body = new LinkedHashMap<>();
        for (int step = 0; step < 8; step++) {
            body.put("field" + step, "value-" + (id + step));
            LOGGER.debug("order {} step {} value {}", id, step, id * 31L + step);
        }
        if (id % 100 == 99) {
            LOGGER.error("order {} failed: payment declined", id);
            return ResponseEntity.internalServerError().body(body);
        }
        LOGGER.info("order {} done", id);
        return ResponseEntity.ok(body);
    }
}
