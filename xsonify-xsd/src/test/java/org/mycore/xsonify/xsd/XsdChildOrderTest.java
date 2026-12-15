package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * Tests the check of the child order against the content model, and sorting into a valid order.
 */
public class XsdChildOrderTest {

    private static final String NS = "https://test.com/order";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("childOrderTest.xsd");
    }

    @Test
    public void sequence() {
        XsdChildOrder order = order("sequence");
        assertTrue(order.isValid(names("a", "c")));
        assertTrue(order.isValid(names("a", "b", "b", "d", "e", "e", "e")));
        // too many b, both of the choice, a missing, wrong order
        assertFalse(order.isValid(names("a", "b", "b", "b", "c")));
        assertFalse(order.isValid(names("a", "c", "d")));
        assertFalse(order.isValid(names("c")));
        assertFalse(order.isValid(names("c", "a")));
        // incomplete
        assertFalse(order.isValid(names("a")));
        assertFalse(order.isValid(List.of()));
        // unknown
        assertFalse(order.isValid(names("a", "c", "x")));
    }

    @Test
    public void positions() {
        XsdChildOrder order = order("sequence");
        assertEquals(0, order.getPosition(name("a")));
        assertEquals(1, order.getPosition(name("b")));
        // the elements of a choice share a position
        assertEquals(2, order.getPosition(name("c")));
        assertEquals(2, order.getPosition(name("d")));
        assertEquals(3, order.getPosition(name("e")));
        assertEquals(Integer.MAX_VALUE, order.getPosition(name("x")));
    }

    @Test
    public void toValidOrder() {
        XsdChildOrder order = order("sequence");
        List<XmlExpandedName> valid = names("a", "b", "c");
        assertSame(valid, order.toValidOrder(valid, n -> n));
        assertEquals(names("a", "b", "b", "d", "e"), order.toValidOrder(names("e", "d", "b", "a", "b"), n -> n));
        // no order is valid, not even with missing children (c and d are a choice): kept
        List<XmlExpandedName> invalid = names("c", "d", "a");
        assertSame(invalid, order.toValidOrder(invalid, n -> n));
    }

    /**
     * Required children are missing, e.g. in a form draft: the order which is valid once they are added.
     */
    @Test
    public void incomplete() {
        XsdChildOrder order = order("sequence");
        // a and one of c or d are missing
        assertFalse(order.isValid(names("b", "e")));
        assertTrue(order.isValidIfCompleted(names("b", "e")));
        assertFalse(order.isValidIfCompleted(names("e", "b")));
        assertEquals(names("b", "e"), order.toValidOrder(names("e", "b"), n -> n));
        // valid once completed: kept
        List<XmlExpandedName> draft = names("a", "e");
        assertSame(draft, order.toValidOrder(draft, n -> n));
    }

    @Test
    public void severalPositions() {
        XsdChildOrder order = order("branches");
        // b has the position of the first branch, c of the second: the same, but c, b isn't valid
        assertEquals(names("b", "c"), order.toValidOrder(names("c", "b"), n -> n));
        assertEquals(names("a", "b"), order.toValidOrder(names("b", "a"), n -> n));
        assertTrue(order.canBeValid(names("c", "b")));
        assertFalse(order.canBeValid(names("a", "c")));
    }

    @Test
    public void all() {
        XsdChildOrder order = order("all");
        assertTrue(order.isValid(names("a", "b")));
        assertTrue(order.isValid(names("b", "a")));
        assertFalse(order.isValid(names("a", "x")));
    }

    @Test
    public void allGroup() {
        XsdChildOrder order = order("allShape");
        assertTrue(order.isValid(names("circle", "n")));
        assertTrue(order.isValid(names("n", "roundedSquare")));
        // the required shape is missing, two shapes
        assertFalse(order.isValid(names("n")));
        assertFalse(order.canBeValid(names("n")));
        assertTrue(order.isValidIfCompleted(names("n")));
        assertFalse(order.isValid(names("n", "circle", "square")));
        assertFalse(order.isValid(List.of()));
    }

    @Test
    public void largeMinimum() {
        XsdChildOrder order = order("forty");
        assertFalse(order.isValid(Collections.nCopies(39, name("a"))));
        assertTrue(order.isValid(Collections.nCopies(40, name("a"))));
        assertFalse(order.isValid(Collections.nCopies(41, name("a"))));
    }

    @Test
    public void tooManyStates() {
        assertNull(order("nestedBounds"));
        // also kept
        assertNull(order("nestedBounds"));
    }

    /**
     * The order is built on first use and kept, also if several threads use it first at the same time.
     */
    @Test
    public void builtOnce() throws Exception {
        Xsd fresh = XsdUtil.getXsdFromResource("childOrderTest.xsd");
        List<String> localNames = List.of("sequence", "all", "drawing", "branches", "allShape", "manyNames", "empty");
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            List<Future<List<XsdChildOrder>>> results = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                results.add(executor.submit(() -> localNames.stream()
                    .map(localName -> fresh.getGlobalElementDeclaration(name(localName)).getChildOrder())
                    .toList()));
            }
            List<XsdChildOrder> first = results.getFirst().get();
            first.forEach(Assertions::assertNotNull);
            for (Future<List<XsdChildOrder>> result : results) {
                List<XsdChildOrder> orders = result.get();
                for (int i = 0; i < orders.size(); i++) {
                    assertSame(first.get(i), orders.get(i));
                }
            }
        }
    }

    /**
     * A required child is missing: no order is valid, which the search finds without trying the orders of the
     * groups.
     */
    @Test
    public void missingRequiredChild() {
        XsdChildOrder order = order("manyNames");
        List<XmlExpandedName> children = new ArrayList<>();
        for (int i = 19; i >= 0; i--) {
            children.addAll(Collections.nCopies(50, name("n" + i)));
        }
        assertFalse(order.canBeValid(children));
        assertSame(children, order.toValidOrder(children, n -> n));
        List<XmlExpandedName> complete = new ArrayList<>(children);
        complete.addFirst(name("required"));
        assertEquals(name("required"), order.toValidOrder(complete, n -> n).getLast());
    }

    @Test
    public void selectValid() {
        XsdChildOrder order = order("sequence");
        // the required a, and one of the choice: the later one
        assertEquals(bits(0, 3), order.selectValid(names("a", "b", "c", "d"), bits(0, 1, 2, 3)));
        assertEquals(bits(0, 1, 3), order.selectValid(names("a", "b", "c", "d"), bits(2, 3)));
        // already valid without the optional children
        assertEquals(bits(0, 2), order.selectValid(names("a", "b", "c", "e"), bits(1, 3)));
        // the order isn't changed: c can't precede a
        assertNull(order.selectValid(names("c", "a"), bits(0)));
        assertEquals(bits(1, 2), order.selectValid(names("c", "a", "d"), bits(0, 2)));
        // xs:all
        XsdChildOrder all = order("all");
        assertEquals(bits(2), all.selectValid(names("b", "a", "a"), bits(0, 1, 2)));
        assertEquals(bits(0), all.selectValid(names("a", "b"), bits(1)));
        // too many a
        assertNull(all.selectValid(names("a", "a"), bits()));
    }

    /**
     * A required child too many: no order is valid, but every group can be stepped through. The search is limited
     * by its automaton steps, not only by the orders it tries.
     */
    @Test
    public void searchLimit() {
        XsdChildOrder order = order("manyNames");
        List<XmlExpandedName> children = new ArrayList<>();
        for (int i = 19; i >= 0; i--) {
            children.addAll(Collections.nCopies(50, name("n" + i)));
        }
        children.addAll(names("required", "required"));
        long start = System.nanoTime();
        assertFalse(order.canBeValid(children));
        assertSame(children, order.toValidOrder(children, n -> n));
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertTrue(millis < 1000, "took " + millis + " ms");
    }

    /**
     * Each step can visit a large part of the automaton: the search is limited by the states it visits.
     */
    @Test
    public void searchLimitByStates() {
        XsdChildOrder order = order("deepBounds");
        assertTrue(order.isValid(names("e0", "e21", "e0", "required")));
        List<XmlExpandedName> children = new ArrayList<>();
        for (int i = 21; i >= 0; i--) {
            children.add(name("e" + i));
        }
        children.addAll(names("required", "required"));
        long start = System.nanoTime();
        assertSame(children, order.toValidOrder(children, n -> n));
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertTrue(millis < 1000, "took " + millis + " ms");
    }

    /**
     * More names than a long has bits.
     */
    @Test
    public void manyGroups() {
        XsdChildOrder order = order("seventyNames");
        List<XmlExpandedName> children = new ArrayList<>();
        for (int i = 69; i >= 0; i--) {
            children.add(name("e" + i));
        }
        assertFalse(order.isValid(children));
        assertTrue(order.canBeValid(children));
        assertEquals(children.reversed(), order.toValidOrder(children, n -> n));
    }

    @Test
    public void largeBound() {
        XsdChildOrder order = order("largeBound");
        assertFalse(order.isValid(names("a")));
        assertTrue(order.isValid(names("a", "a")));
        // counted as unbounded
        assertTrue(order.isValid(Collections.nCopies(2000, name("a"))));
    }

    @Test
    public void empty() {
        XsdChildOrder order = order("empty");
        assertTrue(order.isValid(List.of()));
        assertFalse(order.isValid(names("a")));
        assertNull(xsd.getGlobalElementDeclaration(name("simple")).getChildOrder());
    }

    @Test
    public void wildcards() {
        XsdChildOrder other = order("otherWildcard");
        assertTrue(other.isValid(List.of(name("a"), new XmlExpandedName("x", "https://other.com"))));
        // not the target namespace, not the absent one
        assertFalse(other.isValid(names("a", "x")));
        assertFalse(other.isValid(List.of(name("a"), new XmlExpandedName("x", ""))));
        assertEquals(1, other.getPosition(new XmlExpandedName("x", "https://other.com")));

        // a strict wildcard doesn't take the misplaced local b, so a, b is sorted
        XsdChildOrder strict = order("strictWildcard");
        assertFalse(strict.isValid(names("a", "b")));
        assertEquals(names("b", "a"), strict.toValidOrder(names("a", "b"), n -> n));
        // a global element
        assertTrue(strict.isValid(names("a", "simple")));
        // a lax one does: accepted as valid
        assertTrue(order("laxWildcard").isValid(names("a", "b")));

        XsdChildOrder local = order("localWildcard");
        assertTrue(local.isValid(List.of(new XmlExpandedName("x", ""), name("a"))));
        assertFalse(local.isValid(names("x", "a")));
    }

    @Test
    public void substitutionGroup() {
        XsdChildOrder order = order("drawing");
        assertTrue(order.isValid(names("title", "circle", "roundedSquare", "square", "note")));
        // the head is abstract
        assertFalse(order.isValid(names("title", "shape")));
        assertEquals(names("title", "square", "circle", "note"),
            order.toValidOrder(names("note", "square", "title", "circle"), n -> n));
    }

    private static XsdChildOrder order(String localName) {
        return xsd.getGlobalElementDeclaration(name(localName)).getChildOrder();
    }

    private static XmlExpandedName name(String localName) {
        return new XmlExpandedName(localName, NS);
    }

    private static BitSet bits(int... indices) {
        BitSet bits = new BitSet();
        Arrays.stream(indices).forEach(bits::set);
        return bits;
    }

    private static List<XmlExpandedName> names(String... localNames) {
        return Arrays.stream(localNames).map(XsdChildOrderTest::name).toList();
    }

}
