package tools.jackson.databind.jsontype.vld;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.*;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.jsontype.PolymorphicTypeValidator;
import tools.jackson.databind.testutil.DatabindTestUtil;

import static org.junit.jupiter.api.Assertions.*;

/**
 * [databind#5988] name-prefix matchers of {@code BasicPolymorphicTypeValidator}
 * must also apply to array element types.
 */
public class BasicPTVArrayNamePrefix5988Test extends DatabindTestUtil
{
    // Fully-qualified name of this test class -- works as a name-prefix matcher
    // for every nested helper (SafePayload, FakeGadget, ObjectWrapper) via their
    // "outer.Name$Nested" form. Used in namePrefixAllowsBothElementAndArray.
    private static final String OWN_CLASS_NAME_PREFIX =
            BasicPTVArrayNamePrefix5988Test.class.getName();

    /**
     * Records every constructor invocation; lets the tests prove that an
     *  un-allow-listed type is not actually instantiated.
     */
    static final List<String> INSTANTIATIONS = new ArrayList<>();

    /**
     * Stand-in "unsafe" type. Completely benign in itself -- only side effect is
     * recording its own instantiation. {@code final} so default typing emits no
     * per-element type id.
     */
    static final class FakeGadget {
        public String cmd;
        public FakeGadget() {
            INSTANTIATIONS.add(FakeGadget.class.getName());
        }
    }

    static final class SafePayload {
        public int data;
        public SafePayload() { }
    }

    static final class ObjectWrapper {
        public Object value;
        protected ObjectWrapper() { }
    }

    // For [databind#5988]: name-prefix matchers must also apply to array element
    // types after unwrap. Previously validateSubType() consulted only the class-
    // based matchers, so allowIfSubType("tools.jackson...") (a name matcher)
    // would allow SafePayload directly but reject SafePayload[].
    @Test
    public void namePrefixAllowsBothElementAndArray() throws Exception
    {
        PolymorphicTypeValidator ptv = BasicPolymorphicTypeValidator.builder()
                // Name prefix matcher only -- no class matcher is registered.
                .allowIfSubType(OWN_CLASS_NAME_PREFIX)
                .allowIfSubTypeIsArray()
                .build();
        ObjectMapper mapper = jsonMapperBuilder()
                .activateDefaultTyping(ptv, DefaultTyping.NON_FINAL)
                .build();

        final String arrayId = "[L" + SafePayload.class.getName() + ";";
        final String json = "{\"value\":[\"" + arrayId + "\",[{\"data\":42}]]}";

        ObjectWrapper out = mapper.readValue(json, ObjectWrapper.class);
        assertNotNull(out);
        assertEquals(SafePayload[].class, out.value.getClass());
        SafePayload[] arr = (SafePayload[]) out.value;
        assertEquals(1, arr.length);
        assertEquals(42, arr[0].data);
    }

    // For [databind#5988]: even after the name-matcher fix, an array whose element
    // type is NOT covered by the name prefix must still be denied.
    @Test
    public void namePrefixDeniesUnmatchedArrayElement() throws Exception
    {
        PolymorphicTypeValidator ptv = BasicPolymorphicTypeValidator.builder()
                // Name prefix that intentionally does NOT cover FakeGadget.
                .allowIfSubType("nonexistent.package.")
                .allowIfSubTypeIsArray()
                .build();
        ObjectMapper mapper = jsonMapperBuilder()
                .activateDefaultTyping(ptv, DefaultTyping.NON_FINAL)
                .build();

        final String classId = FakeGadget.class.getName();
        final String arrayId = "[L" + classId + ";";
        final String json = "{\"value\":[\"" + arrayId + "\",[{\"cmd\":\"x\"}]]}";

        INSTANTIATIONS.clear();
        InvalidTypeIdException denied = assertThrows(InvalidTypeIdException.class,
                () -> mapper.readValue(json, ObjectWrapper.class),
                "FakeGadget[] must be denied: FakeGadget is not covered by name prefix");
        verifyException(denied, arrayId);
        assertEquals(0, INSTANTIATIONS.size());
    }
}
