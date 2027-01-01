package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.ConditionalOnBusinessStreams;
import org.ikasan.dashboard.business.stream.link.FoundIn.Kind;
import org.ikasan.dashboard.business.stream.link.FoundStreams.FoundStream;
import org.ikasan.spec.metadata.BusinessStreamMetadataSearchResults;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds business streams by the names of what is in them: modules, flows, queues, topics, directories, files, and what a
 * user wrote on the drawing.
 * <p>
 * The names of all streams are in memory, for all users. The endpoints of their flows are those the {@link FlowLinkService}
 * has, so a stream is found by the queue a flow of it uses though nobody drew the queue. The streams are read with the flows
 * ({@link FlowLinkRefreshConfiguration}), and one that this dashboard saves or deletes is changed at once
 * ({@link SearchedBusinessStreamMetaDataService}). What a user may see is decided at each search.
 */
@Service
@ConditionalOnBusinessStreams
public class BusinessStreamSearchService
{
    private static final Logger logger = LoggerFactory.getLogger(BusinessStreamSearchService.class);

    /** The fewest characters that are searched. Names such as FX and MQ have two, and one is in nearly every stream. */
    public static final int SHORTEST_TEXT = 2;

    /** How many streams are in memory with all of their JSON at a time. */
    static final int STREAMS_AT_A_TIME = 25;

    /** Longer texts are not compared with patterns, which could take long. No file, queue or topic has a longer name. */
    private static final int LONGEST_NAME = 255;

    private static final Comparator<DrawnStream> BY_NAME = Comparator.comparing(DrawnStream::name, String.CASE_INSENSITIVE_ORDER)
        .thenComparing(DrawnStream::name);
    private static final Comparator<FoundIn> BY_KIND_AND_TYPE = Comparator.comparing(FoundIn::kind)
        .thenComparing(found -> found.type() == null ? "" : found.type().label());

    private final BusinessStreamMetaDataService<BusinessStreamMetaData> stored;
    private final FlowLinkService flowLinkService;

    /** The streams by their id, or null until they are read for the first time. */
    private volatile Map<String, DrawnStream> streams;

    /** What was saved, or deleted, since the reading that is going on has started. Null when none is going on. */
    private Map<String, Optional<DrawnStream>> changedWhileReading;
    private final Object changes = new Object();

    public BusinessStreamSearchService(@Qualifier("businessStreamMetaDataService") BusinessStreamMetaDataService<BusinessStreamMetaData> stored,
                                       FlowLinkService flowLinkService)
    {
        this.stored = stored;
        this.flowLinkService = flowLinkService;
    }

    /**
     * Whether a text is long enough to be searched. Space around it does not count.
     */
    public static boolean isSearched(String text)
    {
        return !searched(text).isEmpty();
    }

    private static String searched(String text)
    {
        String searched = text == null ? "" : DrawnStreamReader.oneLine(text);
        return searched.codePointCount(0, searched.length()) < SHORTEST_TEXT ? "" : searched;
    }

    /**
     * Find the business streams a user may see that have a text in them.
     *
     * @param text part of a name, in upper or lower case. One that is not {@link #isSearched searched} finds what no text
     *             finds: all streams.
     * @param access what the user may see.
     * @param offset how many streams to leave out.
     * @param limit how many streams to give at most.
     * @return the streams.
     */
    public FoundStreams find(String text, StreamAccess access, int offset, int limit)
    {
        String searched = searched(text);
        if(searched.isEmpty() && access.everyStream()) {
            // nothing to look up: the store also has what another dashboard has just saved
            BusinessStreamMetadataSearchResults all = this.stored.find(null, offset, limit);
            return new FoundStreams(all.getResultList().stream()
                .map(stream -> new FoundStream(stream.getName(), stream.getDescription(), List.of())).toList(), all.getTotalNumberOfResults());
        }

        Map<String, List<SimplifiedFlow>> flows = this.flowLinkService.flowsByName();
        List<FoundStream> found = this.streams().values().stream().sorted(BY_NAME)
            .flatMap(stream -> find(searched, stream, flows, access).stream())
            .toList();

        return new FoundStreams(found.stream().skip(offset).limit(limit).toList(), found.size());
    }

    private static Optional<FoundStream> find(String text, DrawnStream stream, Map<String, List<SimplifiedFlow>> flows, StreamAccess access)
    {
        List<SimplifiedFlow> visibleFlows = stream.flows().stream()
            .flatMap(name -> flows.getOrDefault(name, List.of()).stream())
            .filter(flow -> access.module().test(flow.moduleName()))
            .toList();
        if(!access.everyStream() && visibleFlows.isEmpty()) {
            return Optional.empty();
        }

        List<FoundIn> foundIn = text.isEmpty() ? List.of() : foundIn(text, stream, flows, visibleFlows);
        return text.isEmpty() || !foundIn.isEmpty() ? Optional.of(new FoundStream(stream.name(), stream.description(), foundIn)) : Optional.empty();
    }

    /**
     * What is drawn is searched for everyone who is listed the stream, and the configuration of a flow only for those who
     * may see its module.
     *
     * @return what the text is in: what is of one kind and type together, and of these the name that is most like the text first.
     */
    private static List<FoundIn> foundIn(String text, DrawnStream stream, Map<String, List<SimplifiedFlow>> flows, List<SimplifiedFlow> visibleFlows)
    {
        Map<FoundIn, Likeness> found = new HashMap<>();
        if(contains(stream.name(), text)) {
            add(found, FoundIn.of(Kind.STREAM, stream.name()), stream.name(), text);
        }
        stream.flows().forEach(flow -> {
            String module = moduleOf(flow, flows.getOrDefault(flow, List.of()));
            boolean inModule = contains(module, text);
            if(inModule) {
                add(found, FoundIn.of(Kind.MODULE, module), module, text);
            }
            String withoutModule = module.isEmpty() ? flow : flow.substring(module.length() + 1);
            // the text can also begin in the name of the module and end in that of the flow
            String searched = inModule || contains(withoutModule, text) ? withoutModule : flow;
            if(contains(searched, text)) {
                add(found, FoundIn.of(Kind.FLOW, flow), searched, text);
            }
        });

        List<EndpointUse> uses = visibleFlows.stream().flatMap(flow -> Stream.concat(flow.consumesFrom().stream(), flow.producesTo().stream())).toList();
        uses.forEach(use -> {
            Endpoint endpoint = use.endpoint();
            if(use.namePattern() ? isTakenBy(endpoint.name(), text) : contains(endpoint.name(), text)) {
                add(found, FoundIn.place(endpoint.type(), endpoint.name()), endpoint.name(), text);
            }
            if(use.fileName() != null && contains(use.fileName(), text)) {
                add(found, FoundIn.of(Kind.FILE, use.fileName()), use.fileName(), text);
            }
            if(use.filePattern() != null && isTakenBy(use.filePattern(), text)) {
                add(found, FoundIn.of(Kind.FILE, use.filePattern()), use.filePattern(), text);
            }
        });
        stream.channels().stream().filter(channel -> contains(channel, text))
            .forEach(channel -> add(found, drawnPlace(channel, uses), channel, text));

        stream.systems().stream().filter(system -> contains(system, text))
            .forEach(system -> add(found, FoundIn.of(Kind.SYSTEM, system), system, text));
        stream.texts().stream().filter(drawn -> contains(drawn, text))
            .forEach(drawn -> add(found, FoundIn.of(Kind.TEXT, drawn), drawn, text));

        return found.entrySet().stream()
            .sorted(Map.Entry.<FoundIn, Likeness>comparingByKey(BY_KIND_AND_TYPE).thenComparing(Map.Entry.comparingByValue())
                .thenComparing(entry -> entry.getKey().name()))
            .map(Map.Entry::getKey).toList();
    }

    private static void add(Map<FoundIn, Likeness> found, FoundIn foundIn, String name, String text)
    {
        found.putIfAbsent(foundIn, Likeness.of(name, text));
    }

    /** How much a name in which a text was found is like the text. */
    private enum Likeness
    {
        SAME,
        /** The name begins with the text, or is a pattern that takes it. */
        BEGINNING,
        PART;

        private static Likeness of(String name, String text)
        {
            if(name.equalsIgnoreCase(text)) {
                return SAME;
            }
            return name.regionMatches(true, 0, text, 0, text.length()) || !contains(name, text) ? BEGINNING : PART;
        }
    }

    /** A place on the drawing is the one of that name that a flow of the stream uses, unless it could be one of several types. */
    private static FoundIn drawnPlace(String channel, List<EndpointUse> uses)
    {
        Set<FoundIn> places = uses.stream()
            .filter(use -> !use.namePattern())
            .map(EndpointUse::endpoint)
            .filter(endpoint -> DrawnStreamReader.plainName(endpoint.name()).equals(DrawnStreamReader.plainName(channel)))
            .map(endpoint -> FoundIn.place(endpoint.type(), endpoint.name()))
            .collect(Collectors.toSet());
        return places.size() == 1 ? places.iterator().next() : FoundIn.of(Kind.CHANNEL, channel);
    }

    /** The module of a flow that the dashboard does not know any more is taken to end at the first dot. */
    private static String moduleOf(String flow, List<SimplifiedFlow> known)
    {
        return known.isEmpty() ? flow.substring(0, Math.max(0, flow.indexOf('.'))) : known.getFirst().moduleName();
    }

    private static boolean contains(String name, String text)
    {
        for(int i = 0; i <= name.length() - text.length(); i++) {
            if(name.regionMatches(true, i, text, 0, text.length())) {
                return true;
            }
        }
        return false;
    }

    /** Whether text is part of a pattern, or a name the pattern takes. One that takes every name says nothing about this one. */
    private static boolean isTakenBy(String pattern, String text)
    {
        return contains(pattern, text)
            || (text.length() <= LONGEST_NAME && !FlowLinks.takesEveryName(pattern) && EndpointRule.matchesExpression("(?i)" + pattern, text).orElse(false));
    }

    /** The streams as last read. They are read here when that has not been done, or has failed every time. */
    private Map<String, DrawnStream> streams()
    {
        Map<String, DrawnStream> current = this.streams;
        if(current != null) {
            return current;
        }
        synchronized(this) {
            if(this.streams == null) {
                refresh();
            }
            return this.streams;
        }
    }

    /**
     * Read the names of all business streams. When this fails, those read before stay in use.
     */
    public synchronized void refresh()
    {
        long start = System.nanoTime();
        synchronized(this.changes) {
            this.changedWhileReading = new HashMap<>();
        }
        try {
            Map<String, DrawnStream> read = readAll();
            Map<String, DrawnStream> before = this.streams;
            if(before != null && !read.keySet().containsAll(before.keySet())) {
                // it was deleted, or left out: when a stream is saved or deleted between two parts, others can move to a part
                // that was read already. Solr moves the one that is saved to the end
                read.putAll(readAll());
            }

            logger.atLevel(this.streams == null ? Level.INFO : Level.DEBUG).log("Read the names in [{}] business streams in [{}] ms",
                read.size(), (System.nanoTime() - start) / 1_000_000);
            synchronized(this.changes) {
                this.changedWhileReading.forEach((id, stream) -> apply(read, id, stream));
                this.streams = Map.copyOf(read);
            }
        }
        catch(RuntimeException e) {
            logger.error("Could not read the business streams to search them. {}", this.streams == null
                ? "It is tried again when a user searches" : "The search goes on with those read before", e);
            throw e;
        }
        finally {
            synchronized(this.changes) {
                this.changedWhileReading = null;
            }
        }
    }

    private Map<String, DrawnStream> readAll()
    {
        Map<String, DrawnStream> read = new HashMap<>();
        List<BusinessStreamMetaData> some;
        int offset = 0;
        do {
            some = this.stored.findAll(offset, STREAMS_AT_A_TIME);
            some.forEach(stream -> read.put(stream.getId(), DrawnStreamReader.read(stream)));
            offset += STREAMS_AT_A_TIME;
        }
        while(some.size() == STREAMS_AT_A_TIME);
        return read;
    }

    /**
     * A business stream was saved: it is found by what is in it now.
     */
    void saved(BusinessStreamMetaData<?> stream)
    {
        change(stream.getId(), Optional.of(DrawnStreamReader.read(stream)));
    }

    /**
     * A business stream was deleted: it is not found any more.
     */
    void deleted(String id)
    {
        change(id, Optional.empty());
    }

    private void change(String id, Optional<DrawnStream> stream)
    {
        synchronized(this.changes) {
            if(this.changedWhileReading != null) {
                this.changedWhileReading.put(id, stream);
            }
            // when none are read yet, the first reading finds the change in the store
            if(this.streams != null) {
                Map<String, DrawnStream> changed = new HashMap<>(this.streams);
                apply(changed, id, stream);
                this.streams = Map.copyOf(changed);
            }
        }
    }

    private static void apply(Map<String, DrawnStream> streams, String id, Optional<DrawnStream> stream)
    {
        stream.ifPresentOrElse(saved -> streams.put(id, saved), () -> streams.remove(id));
    }
}
