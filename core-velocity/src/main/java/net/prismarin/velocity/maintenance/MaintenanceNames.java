package net.prismarin.velocity.maintenance;

import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

record MaintenanceNames(Set<String> servers, Set<String> groups, Set<String> access) {

    static MaintenanceNames of(Collection<String> servers, Collection<String> groups, Collection<String> access) {
        return new MaintenanceNames(lower(servers), lower(groups), Set.copyOf(access));
    }

    private static Set<String> lower(Collection<String> names) {
        Set<String> sorted = new TreeSet<>();
        names.forEach(name -> sorted.add(name.toLowerCase(Locale.ROOT)));
        return Collections.unmodifiableSet(sorted);
    }
}
