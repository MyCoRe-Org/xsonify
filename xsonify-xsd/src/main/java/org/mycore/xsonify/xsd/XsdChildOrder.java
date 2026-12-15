package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import org.apache.xerces.xs.StringList;
import org.apache.xerces.xs.XSElementDeclaration;
import org.apache.xerces.xs.XSModel;
import org.apache.xerces.xs.XSModelGroup;
import org.apache.xerces.xs.XSObjectList;
import org.apache.xerces.xs.XSParticle;
import org.apache.xerces.xs.XSTerm;
import org.apache.xerces.xs.XSWildcard;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * The order the content model of an element allows for its child elements. It checks a sequence of child names, and
 * brings children into the order of the content model, e.g. for JSON whose keys a client appended in any order.
 * <p>
 * The check accepts every valid sequence, and a few invalid ones: a lax or skip wildcard accepts any element of its
 * namespaces, and a maximum more than {@value #MAX_COUNTED_OCCURS} above the minimum counts as unbounded. Minimums
 * are checked exactly, and so is an {@code xs:all} group, which is a whole content model; an {@code xs:all} group
 * elsewhere (XML Schema 1.1) accepts its elements in any number. It doesn't backtrack: a nondeterministic automaton is
 * run on the names, so the time is linear in the number of children.
 * </p>
 * <p>
 * The automaton contains a copy of a particle per counted occurrence, so nested occurrence bounds multiply its size.
 * A content model which needs more than {@value #MAX_STATES} states has no order ({@link #of} returns null).
 * </p>
 * <p>
 * Instances are immutable and can be shared between threads.
 * </p>
 */
public final class XsdChildOrder {

    /**
     * Occurrence bounds up to this value are checked exactly, the automaton contains a copy of the particle per
     * occurrence.
     */
    static final int MAX_COUNTED_OCCURS = 32;

    /**
     * The most states the automaton of a content model can have.
     */
    static final int MAX_STATES = 100_000;

    /**
     * The search for a valid order of the children gives up after visiting this many states of the automaton, plus
     * {@value #SEARCH_STATES_PER_CHILD} per child: in its steps on the children and its checks if the end can be
     * reached. A valid order takes a step per child, and a group which doesn't fit usually fails on its first child.
     */
    static final int MAX_SEARCH_STATES = 1_000_000;

    static final int SEARCH_STATES_PER_CHILD = 100;

    /**
     * The selection of optional children gives up after visiting this many states of the automaton, summed over the
     * children.
     */
    static final int MAX_SELECT_STATES = 1_000_000;

    // edges[state]: the transitions on a child name; epsilon[state]: the transitions without one
    private final List<List<Edge>> edges;

    private final List<int[]> epsilon;

    private final int start;

    private final int end;

    // the position of a child in the content model: elements of one choice share it
    private final Map<XmlExpandedName, Integer> positions;

    private final List<Map.Entry<Predicate<XmlExpandedName>, Integer>> wildcardPositions;

    // a content model which is an xs:all group, checked without the automaton; otherwise null
    private final AllGroup allGroup;

    private XsdChildOrder(Builder builder, Fragment fragment, AllGroup allGroup) {
        this.edges = builder.edges.stream().map(List::copyOf).toList();
        this.epsilon = builder.epsilon.stream()
            .map(targets -> targets.stream().mapToInt(Integer::intValue).toArray())
            .toList();
        this.start = fragment.start();
        this.end = fragment.end();
        this.positions = Map.copyOf(builder.positions);
        this.wildcardPositions = List.copyOf(builder.wildcardPositions);
        this.allGroup = allGroup;
    }

    /**
     * Builds the order of a content model.
     *
     * @param model    the schema, for the members of substitution groups and the global elements
     * @param particle the particle of the content model, null if the element has no child elements
     * @return the order, null if the automaton would have more than {@value #MAX_STATES} states
     */
    static XsdChildOrder of(XSModel model, XSParticle particle) {
        Builder builder = new Builder(model);
        Fragment fragment;
        AllGroup allGroup = null;
        try {
            if (particle == null) {
                int state = builder.newState();
                fragment = new Fragment(state, state);
            } else {
                fragment = builder.particle(particle);
                builder.position(particle, 0);
                allGroup = builder.allGroup(particle);
            }
        } catch (TooManyStatesException tooMany) {
            return null;
        }
        return new XsdChildOrder(builder, fragment, allGroup);
    }

    /**
     * Checks if the content model allows the child elements in this order.
     *
     * @param childNames the names of the child elements, in document order
     * @return true if the order is valid; see the class description for the few invalid ones it accepts
     */
    public boolean isValid(List<XmlExpandedName> childNames) {
        return accepts(childNames, false);
    }

    /**
     * Checks if the child elements are in a valid order if missing ones were added, e.g. the required elements a
     * form doesn't have yet.
     *
     * @param childNames the names of the child elements, in document order
     * @return true if the order is valid once the missing child elements are added
     */
    public boolean isValidIfCompleted(List<XmlExpandedName> childNames) {
        return accepts(childNames, true);
    }

    /**
     * Checks if the child elements are valid in their order or in the order {@link #toValidOrder} brings them into.
     *
     * @param childNames the names of the child elements, in document order
     * @return true if the child elements can be valid
     */
    public boolean canBeValid(List<XmlExpandedName> childNames) {
        return isValid(childNames) || allGroup == null && search(childNames, name -> name, false) != null;
    }

    /**
     * Brings children into a valid order. A valid order is kept. Otherwise, the children are grouped by name, and the
     * groups are put into a valid order: the order of their positions in the content model is tried first, other
     * orders after it, e.g. if an element occurs in several branches of a choice. Children of the same name keep
     * their order.
     * <p>
     * If no order is valid, e.g. because a required child is missing, the same applies to the order which is valid
     * once the missing children are added: it is kept, otherwise searched for. If there is none either, the order is
     * kept.
     * </p>
     *
     * @param children the children, in document order
     * @param nameOf   the name of a child
     * @param <T>      the type of the children
     * @return the children in a valid order, the given list if it is kept
     */
    public <T> List<T> toValidOrder(List<T> children, Function<T, XmlExpandedName> nameOf) {
        List<XmlExpandedName> names = children.stream().map(nameOf).toList();
        if (isValid(names) || allGroup != null) {
            // xs:all: any order is valid, if any is
            return children;
        }
        List<T> ordered = search(children, nameOf, false);
        if (ordered != null) {
            return ordered;
        }
        if (isValidIfCompleted(names)) {
            return children;
        }
        ordered = search(children, nameOf, true);
        return ordered != null ? ordered : children;
    }

    /**
     * Selects the fewest of the optional children which, kept with the others, make the children valid in their
     * order, e.g. the empty elements a form leaves of which a required choice needs one. Of selections of the same
     * size, one with later children is preferred.
     *
     * @param childNames the names of the children, in document order
     * @param optional   the indices of the children which can be left out
     * @return the indices of the children to keep, null if no selection is valid or the selection gives up
     */
    public BitSet selectValid(List<XmlExpandedName> childNames, BitSet optional) {
        if (allGroup != null) {
            return allGroup.select(childNames, optional);
        }
        int count = childNames.size();
        // per child and the end: the states before it, reached from an entry state without a child
        List<Map<Integer, Integer>> origins = new ArrayList<>(count + 1);
        List<Map<Integer, Entry>> entries = new ArrayList<>(count + 1);
        Map<Integer, Entry> layer = Map.of(start, new Entry(0, -1, false));
        int visited = 0;
        for (int index = 0; ; index++) {
            entries.add(layer);
            Map<Integer, Integer> origin = new HashMap<>();
            Map<Integer, Integer> costs = new LinkedHashMap<>();
            closure(layer, origin, costs);
            origins.add(origin);
            visited += costs.size();
            if (visited > MAX_SELECT_STATES) {
                return null;
            }
            if (index == count) {
                break;
            }
            layer = nextEntries(costs, childNames.get(index), optional.get(index));
            if (layer.isEmpty()) {
                return null;
            }
        }
        if (!origins.get(count).containsKey(end)) {
            return null;
        }
        BitSet keep = new BitSet();
        int state = end;
        for (int index = count; index > 0; index--) {
            Entry entry = entries.get(index).get(origins.get(index).get(state));
            if (entry.kept()) {
                keep.set(index - 1);
            }
            state = entry.previous();
        }
        return keep;
    }

    /**
     * The states reachable from the entry states without a child, with the cost of the cheapest entry: entries of the
     * same cost in their order.
     *
     * @param origin the entry state of each state, filled
     * @param costs  the cost of each state, filled
     */
    private void closure(Map<Integer, Entry> layer, Map<Integer, Integer> origin, Map<Integer, Integer> costs) {
        List<Map.Entry<Integer, Entry>> sorted = new ArrayList<>(layer.entrySet());
        sorted.sort(Comparator.comparingInt(entry -> entry.getValue().cost()));
        for (Map.Entry<Integer, Entry> entry : sorted) {
            int entryState = entry.getKey();
            if (costs.containsKey(entryState)) {
                continue;
            }
            List<Integer> stack = new ArrayList<>(List.of(entryState));
            origin.put(entryState, entryState);
            costs.put(entryState, entry.getValue().cost());
            while (!stack.isEmpty()) {
                for (int target : epsilon.get(stack.removeLast())) {
                    if (!costs.containsKey(target)) {
                        origin.put(target, entryState);
                        costs.put(target, entry.getValue().cost());
                        stack.add(target);
                    }
                }
            }
        }
    }

    /**
     * The entry states after a child: it is kept, which costs one if it is optional, or left out if it is optional.
     * Keeping is preferred if both cost the same.
     */
    private Map<Integer, Entry> nextEntries(Map<Integer, Integer> costs, XmlExpandedName name, boolean optional) {
        Map<Integer, Entry> next = new LinkedHashMap<>();
        costs.forEach((state, cost) -> {
            for (Edge edge : edges.get(state)) {
                if (edge.matcher().test(name)) {
                    addEntry(next, edge.target(), new Entry(optional ? cost + 1 : cost, state, true));
                }
            }
        });
        if (optional) {
            costs.forEach((state, cost) -> addEntry(next, state, new Entry(cost, state, false)));
        }
        return next;
    }

    private static void addEntry(Map<Integer, Entry> entries, int state, Entry entry) {
        Entry present = entries.get(state);
        if (present == null || entry.cost() < present.cost()) {
            entries.put(state, entry);
        }
    }

    /**
     * How the selection enters a state after a child.
     *
     * @param cost     the number of optional children kept up to the child
     * @param previous the state before the child
     * @param kept     whether the child is kept
     */
    private record Entry(int cost, int previous, boolean kept) {
    }

    /**
     * Returns the position of a child in the content model: elements of a sequence have increasing positions, the
     * elements of a choice or {@code xs:all} group share one. An element which occurs more than once in the content
     * model has its first position.
     *
     * @param childName the name of the child
     * @return the position, {@link Integer#MAX_VALUE} if the content model doesn't allow the child
     */
    public int getPosition(XmlExpandedName childName) {
        Integer position = positions.get(childName);
        if (position != null) {
            return position;
        }
        return wildcardPositions.stream()
            .filter(entry -> entry.getKey().test(childName))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElse(Integer.MAX_VALUE);
    }

    /**
     * @param partial whether child elements can be missing
     */
    private boolean accepts(List<XmlExpandedName> childNames, boolean partial) {
        if (allGroup != null) {
            return allGroup.accepts(childNames, partial);
        }
        BitSet states = closure(singleton(start), partial);
        for (XmlExpandedName name : childNames) {
            states = step(states, name, partial);
            if (states.isEmpty()) {
                return false;
            }
        }
        return states.get(end);
    }

    /**
     * @return the states after the child, empty if the child isn't allowed
     */
    private BitSet step(BitSet states, XmlExpandedName name, boolean partial) {
        BitSet next = new BitSet();
        for (int state = states.nextSetBit(0); state >= 0; state = states.nextSetBit(state + 1)) {
            for (Edge edge : edges.get(state)) {
                if (edge.matcher().test(name)) {
                    next.set(edge.target());
                }
            }
        }
        return next.isEmpty() ? next : closure(next, partial);
    }

    /**
     * The states reachable without a child; if child elements can be missing, also by skipping one.
     */
    private BitSet closure(BitSet states, boolean partial) {
        BitSet closure = (BitSet) states.clone();
        List<Integer> stack = new ArrayList<>();
        states.stream().forEach(stack::add);
        while (!stack.isEmpty()) {
            int state = stack.removeLast();
            for (int target : epsilon.get(state)) {
                if (!closure.get(target)) {
                    closure.set(target);
                    stack.add(target);
                }
            }
            if (partial) {
                for (Edge edge : edges.get(state)) {
                    if (!closure.get(edge.target())) {
                        closure.set(edge.target());
                        stack.add(edge.target());
                    }
                }
            }
        }
        return closure;
    }

    /**
     * Searches a valid order of the children, grouped by name: depth first, the groups in the order of their
     * positions first, and remembering the states which failed. Without missing children, a branch is given up as
     * soon as its remaining children can't reach the end.
     *
     * @return the children in a valid order, null if there is none or the search gives up
     */
    private <T> List<T> search(List<T> children, Function<T, XmlExpandedName> nameOf, boolean partial) {
        Map<XmlExpandedName, List<T>> byName = new LinkedHashMap<>();
        children.forEach(child -> byName.computeIfAbsent(nameOf.apply(child), name -> new ArrayList<>()).add(child));
        List<XmlExpandedName> names = List.copyOf(byName.keySet());
        int[] counts = byName.values().stream().mapToInt(List::size).toArray();
        // stable: groups with the same position keep their order
        int[] preferred = IntStream.range(0, names.size()).boxed()
            .sorted(Comparator.comparingInt(group -> getPosition(names.get(group))))
            .mapToInt(Integer::intValue)
            .toArray();
        long maxVisited = MAX_SEARCH_STATES + (long) SEARCH_STATES_PER_CHILD * children.size();
        int[] order = new Search(names, counts, preferred, partial, maxVisited).run();
        if (order == null) {
            return null;
        }
        List<List<T>> groups = List.copyOf(byName.values());
        List<T> ordered = new ArrayList<>(children.size());
        for (int group : order) {
            ordered.addAll(groups.get(group));
        }
        return ordered;
    }

    private final class Search {

        private final List<XmlExpandedName> names;

        private final int[] counts;

        private final int[] preferred;

        private final boolean partial;

        private final int[] order;

        private final Set<Map.Entry<BitSet, BitSet>> failed = new HashSet<>();

        private final long maxVisited;

        private long visited;

        Search(List<XmlExpandedName> names, int[] counts, int[] preferred, boolean partial, long maxVisited) {
            this.names = names;
            this.counts = counts;
            this.preferred = preferred;
            this.partial = partial;
            this.maxVisited = maxVisited;
            this.order = new int[names.size()];
        }

        int[] run() {
            BitSet all = new BitSet();
            all.set(0, names.size());
            return find(all, closure(singleton(start), partial), 0) ? order : null;
        }

        /**
         * @param remaining the groups not in the order yet
         * @param states    the states after the groups in the order
         * @param depth     the number of groups in the order
         * @return true if the remaining groups complete a valid order, which is then in {@link #order}
         */
        private boolean find(BitSet remaining, BitSet states, int depth) {
            if (remaining.isEmpty()) {
                return states.get(end);
            }
            if (!failed.add(Map.entry(remaining, states))) {
                return false;
            }
            if (!partial && !canReachEnd(states, remaining)) {
                return false;
            }
            for (int group : preferred) {
                if (!remaining.get(group)) {
                    continue;
                }
                BitSet next = states;
                for (int i = 0; i < counts[group] && !next.isEmpty(); i++) {
                    int before = next.cardinality();
                    next = step(next, names.get(group), partial);
                    if (!visit(before + next.cardinality())) {
                        return false;
                    }
                }
                if (!next.isEmpty()) {
                    order[depth] = group;
                    BitSet rest = (BitSet) remaining.clone();
                    rest.clear(group);
                    if (find(rest, next, depth + 1)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /**
         * Checks if the end can be reached from the states with the remaining children, in any order and number: if
         * not, e.g. because a required child is missing, no order of them is valid. False as well if the search has
         * used up its states.
         */
        private boolean canReachEnd(BitSet states, BitSet remaining) {
            List<XmlExpandedName> remainingNames = remaining.stream().mapToObj(names::get).toList();
            BitSet reached = (BitSet) states.clone();
            List<Integer> stack = new ArrayList<>();
            states.stream().forEach(stack::add);
            long cost = 0;
            while (!stack.isEmpty()) {
                int state = stack.removeLast();
                cost++;
                List<Integer> targets = new ArrayList<>();
                for (int target : epsilon.get(state)) {
                    targets.add(target);
                }
                for (Edge edge : edges.get(state)) {
                    cost += remainingNames.size();
                    if (remainingNames.stream().anyMatch(edge.matcher())) {
                        targets.add(edge.target());
                    }
                }
                for (int target : targets) {
                    if (!reached.get(target)) {
                        reached.set(target);
                        stack.add(target);
                    }
                }
            }
            return visit(cost) && reached.get(end);
        }

        /**
         * Counts visited states.
         *
         * @return false if the search has used up its states; once it has, every later visit fails as well
         */
        private boolean visit(long states) {
            visited += states;
            return visited <= maxVisited;
        }

    }

    private static BitSet singleton(int state) {
        BitSet set = new BitSet();
        set.set(state);
        return set;
    }

    private record Edge(Predicate<XmlExpandedName> matcher, int target) {
    }

    private record AllParticle(List<XmlExpandedName> names, int min, int max) {
    }

    /**
     * An xs:all group: its elements in any order, each as often as its particle allows.
     *
     * @param optional whether the group can be left out: then no child is valid as well
     */
    private record AllGroup(List<AllParticle> particles, boolean optional) {

        boolean accepts(List<XmlExpandedName> childNames, boolean partial) {
            if (childNames.isEmpty() && optional) {
                return true;
            }
            int[] counts = new int[particles.size()];
            for (XmlExpandedName name : childNames) {
                int particle = indexOf(name);
                if (particle < 0 || ++counts[particle] > particles.get(particle).max()) {
                    return false;
                }
            }
            for (int i = 0; i < counts.length && !partial; i++) {
                if (counts[i] < particles.get(i).min()) {
                    return false;
                }
            }
            return true;
        }

        /**
         * See {@link XsdChildOrder#selectValid}: the later optional children of a particle below its minimum.
         */
        BitSet select(List<XmlExpandedName> childNames, BitSet optional) {
            BitSet keep = new BitSet();
            keep.set(0, childNames.size());
            keep.andNot(optional);
            int[] counts = new int[particles.size()];
            keep.stream().map(index -> indexOf(childNames.get(index))).filter(particle -> particle >= 0)
                .forEach(particle -> counts[particle]++);
            if (!accepts(kept(childNames, keep), false)) {
                for (int index = childNames.size() - 1; index >= 0; index--) {
                    int particle = indexOf(childNames.get(index));
                    if (optional.get(index) && particle >= 0 && counts[particle] < particles.get(particle).min()) {
                        keep.set(index);
                        counts[particle]++;
                    }
                }
            }
            return accepts(kept(childNames, keep), false) ? keep : null;
        }

        private static List<XmlExpandedName> kept(List<XmlExpandedName> childNames, BitSet keep) {
            return keep.stream().mapToObj(childNames::get).toList();
        }

        private int indexOf(XmlExpandedName name) {
            for (int i = 0; i < particles.size(); i++) {
                if (particles.get(i).names().contains(name)) {
                    return i;
                }
            }
            return -1;
        }

    }

    private static final class TooManyStatesException extends RuntimeException {

        TooManyStatesException() {
            super(null, null, false, false);
        }

    }

    private record Fragment(int start, int end) {
    }

    /**
     * Builds a Thompson automaton of the particles, and the positions.
     */
    private static final class Builder {

        private final XSModel model;

        private final List<List<Edge>> edges = new ArrayList<>();

        private final List<List<Integer>> epsilon = new ArrayList<>();

        private final Map<XmlExpandedName, Integer> positions = new HashMap<>();

        private final List<Map.Entry<Predicate<XmlExpandedName>, Integer>> wildcardPositions = new ArrayList<>();

        Builder(XSModel model) {
            this.model = model;
        }

        int newState() {
            if (edges.size() >= MAX_STATES) {
                throw new TooManyStatesException();
            }
            edges.add(new ArrayList<>());
            epsilon.add(new ArrayList<>());
            return edges.size() - 1;
        }

        void connect(int from, int to) {
            epsilon.get(from).add(to);
        }

        /**
         * The particle with its occurrences: the required copies, then optional copies or a loop. More than
         * {@value #MAX_COUNTED_OCCURS} optional copies are a loop.
         */
        Fragment particle(XSParticle particle) {
            int min = particle.getMinOccurs();
            boolean unbounded = particle.getMaxOccursUnbounded()
                || particle.getMaxOccurs() - min > MAX_COUNTED_OCCURS;
            int start = newState();
            int current = start;
            for (int i = 0; i < min; i++) {
                Fragment copy = term(particle.getTerm());
                connect(current, copy.start());
                current = copy.end();
            }
            if (unbounded) {
                Fragment loop = term(particle.getTerm());
                connect(current, loop.start());
                connect(loop.end(), current);
            } else {
                for (int i = min; i < particle.getMaxOccurs(); i++) {
                    Fragment copy = term(particle.getTerm());
                    int next = newState();
                    connect(current, copy.start());
                    connect(copy.end(), next);
                    connect(current, next);
                    current = next;
                }
            }
            return new Fragment(start, current);
        }

        private Fragment term(XSTerm term) {
            int start = newState();
            int end = newState();
            switch (term) {
                case XSElementDeclaration element -> edges.get(start).add(new Edge(elementMatcher(element), end));
                case XSWildcard wildcard -> edges.get(start).add(new Edge(wildcardMatcher(wildcard), end));
                case XSModelGroup group -> {
                    XSObjectList particles = group.getParticles();
                    switch (group.getCompositor()) {
                        case XSModelGroup.COMPOSITOR_SEQUENCE -> {
                            int current = start;
                            for (int i = 0; i < particles.getLength(); i++) {
                                Fragment fragment = particle((XSParticle) particles.item(i));
                                connect(current, fragment.start());
                                current = fragment.end();
                            }
                            connect(current, end);
                        }
                        case XSModelGroup.COMPOSITOR_CHOICE -> {
                            for (int i = 0; i < particles.getLength(); i++) {
                                Fragment fragment = particle((XSParticle) particles.item(i));
                                connect(start, fragment.start());
                                connect(fragment.end(), end);
                            }
                        }
                        default -> {
                            // xs:all: any order, approximated by any number of its particles
                            connect(start, end);
                            for (int i = 0; i < particles.getLength(); i++) {
                                Fragment fragment = particle((XSParticle) particles.item(i));
                                connect(end, fragment.start());
                                connect(fragment.end(), end);
                            }
                        }
                    }
                }
                default -> {
                    // no other terms: an empty fragment
                }
            }
            return new Fragment(start, end);
        }

        /**
         * The content model as an xs:all group of elements, which XML Schema 1.0 only allows as a whole content
         * model.
         *
         * @return the group, null if the content model isn't one
         */
        AllGroup allGroup(XSParticle particle) {
            if (!(particle.getTerm() instanceof XSModelGroup group)
                || group.getCompositor() != XSModelGroup.COMPOSITOR_ALL) {
                return null;
            }
            XSObjectList particles = group.getParticles();
            List<AllParticle> allParticles = new ArrayList<>();
            for (int i = 0; i < particles.getLength(); i++) {
                XSParticle child = (XSParticle) particles.item(i);
                if (!(child.getTerm() instanceof XSElementDeclaration element) || child.getMaxOccursUnbounded()) {
                    return null;
                }
                allParticles.add(new AllParticle(List.copyOf(names(element)), child.getMinOccurs(),
                    child.getMaxOccurs()));
            }
            return new AllGroup(List.copyOf(allParticles), particle.getMinOccurs() == 0);
        }

        /**
         * The position of each child, see {@link XsdChildOrder#getPosition(XmlExpandedName)}.
         *
         * @return the next position after the particle
         */
        int position(XSParticle particle, int position) {
            switch (particle.getTerm()) {
                case XSElementDeclaration element -> {
                    names(element).forEach(name -> positions.putIfAbsent(name, position));
                    return position + 1;
                }
                case XSWildcard wildcard -> {
                    wildcardPositions.add(Map.entry(wildcardMatcher(wildcard), position));
                    return position + 1;
                }
                case XSModelGroup group -> {
                    XSObjectList particles = group.getParticles();
                    boolean sequence = group.getCompositor() == XSModelGroup.COMPOSITOR_SEQUENCE;
                    int next = position;
                    for (int i = 0; i < particles.getLength(); i++) {
                        XSParticle child = (XSParticle) particles.item(i);
                        next = sequence ? position(child, next) : Math.max(next, position(child, position));
                    }
                    return next;
                }
                default -> {
                    return position;
                }
            }
        }

        private Predicate<XmlExpandedName> elementMatcher(XSElementDeclaration element) {
            List<XmlExpandedName> names = names(element);
            return names::contains;
        }

        /**
         * The element and the members of its substitution group, without abstract ones.
         */
        private List<XmlExpandedName> names(XSElementDeclaration element) {
            List<XmlExpandedName> names = new ArrayList<>();
            if (!element.getAbstract()) {
                names.add(name(element));
            }
            XSObjectList members = model.getSubstitutionGroup(element);
            for (int i = 0; members != null && i < members.getLength(); i++) {
                XSElementDeclaration member = (XSElementDeclaration) members.item(i);
                if (!member.getAbstract()) {
                    names.add(name(member));
                }
            }
            return names;
        }

        private static XmlExpandedName name(XSElementDeclaration element) {
            return new XmlExpandedName(element.getName(), element.getNamespace() != null ? element.getNamespace() : "");
        }

        /**
         * The elements a wildcard allows: by namespace, Xerces lists the absent namespace as null. A strict wildcard
         * only allows global elements, which excludes a misplaced local element.
         */
        private Predicate<XmlExpandedName> wildcardMatcher(XSWildcard wildcard) {
            StringList namespaces = wildcard.getNsConstraintList();
            Predicate<XmlExpandedName> namespace = switch (wildcard.getConstraintType()) {
                case XSWildcard.NSCONSTRAINT_LIST -> name -> contains(namespaces, name.uri());
                case XSWildcard.NSCONSTRAINT_NOT -> name -> !contains(namespaces, name.uri());
                default -> name -> true;
            };
            if (wildcard.getProcessContents() != XSWildcard.PC_STRICT) {
                return namespace;
            }
            return namespace.and(name -> model.getElementDeclaration(name.local(),
                name.uri().isEmpty() ? null : name.uri()) != null);
        }

        private static boolean contains(StringList namespaces, String uri) {
            return namespaces.contains(uri.isEmpty() ? null : uri);
        }

    }

}
