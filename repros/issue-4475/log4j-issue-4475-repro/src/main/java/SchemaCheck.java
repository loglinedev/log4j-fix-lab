import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXParseException;

public final class SchemaCheck {

    public static void main(final String[] args) throws Exception {
        final File xsd = new File(args[0]);
        final SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        System.out.println("validator: javax.xml.validation, " + factory.getClass().getName() + ", java "
                + System.getProperty("java.version"));
        final Schema schema = factory.newSchema(xsd);
        for (int i = 1; i < args.length; i++) {
            final File xml = new File(args[i]);
            final List<String> messages = new ArrayList<>();
            final Validator validator = schema.newValidator();
            validator.setErrorHandler(new ErrorHandler() {
                @Override
                public void warning(final SAXParseException e) {
                    messages.add("warning line " + e.getLineNumber() + ": " + e.getMessage());
                }

                @Override
                public void error(final SAXParseException e) {
                    messages.add("error line " + e.getLineNumber() + ": " + e.getMessage());
                }

                @Override
                public void fatalError(final SAXParseException e) {
                    messages.add("fatal line " + e.getLineNumber() + ": " + e.getMessage());
                }
            });
            validator.validate(new StreamSource(xml));
            for (final String message : messages) {
                System.out.println(xml.getName() + ": " + message);
            }
            System.out.println(xml.getName() + (messages.isEmpty() ? " validates" : " fails to validate"));
        }
    }
}
