package reach;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

public class LogServlet extends HttpServlet {
    private static final Log LOG = LogFactory.getLog(LogServlet.class);

    @Override
    protected void doGet(final HttpServletRequest request, final HttpServletResponse response) throws IOException {
        LOG.info("request " + request.getQueryString());
        response.setContentType("text/plain");
        response.getWriter().println("logged by " + LogFactory.getFactory().getClass().getName());
    }
}
