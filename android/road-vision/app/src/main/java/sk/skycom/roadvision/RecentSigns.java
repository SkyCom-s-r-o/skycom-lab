package sk.skycom.roadvision;
import java.util.*;

/** Recent confirmed observations, not active traffic rules. Monotonic time, bounded memory. */
final class RecentSigns {
    static final long TTL_MS=1800;
    static final class Entry {final String label;final long time;Entry(String l,long t){label=l;time=t;}}
    private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
    void observe(String label,long now){SignCatalog s=SignCatalog.of(label);if(s.kind==SignCatalog.Kind.TEXT)return;entries.remove(s.key);entries.put(s.key,new Entry(label,now));while(entries.size()>8)entries.remove(entries.keySet().iterator().next());}
    List<Entry> current(long now){entries.values().removeIf(x->now-x.time>=TTL_MS||now<x.time);List<Entry> out=new ArrayList<>(entries.values());Collections.reverse(out);return out;}
    void clearSpeeds(){entries.values().removeIf(x->SpeedSignRules.speedKind(SignCatalog.of(x.label).kind));}
    void clear(){entries.clear();}
}
