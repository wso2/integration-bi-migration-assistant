/*
 *  Copyright (c) 2026, WSO2 LLC. (http://www.wso2.com).
 *
 *  WSO2 LLC. licenses this file to you under the Apache License,
 *  Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package synapse.converter;

import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Micro Integrator version the source project runs on.
 *
 * @param major major version
 * @param minor minor version
 * @param patch patch version, 0 when not given
 */
public record MiVersion(int major, int minor, int patch) implements Comparable<MiVersion> {

    public static final MiVersion DEFAULT = new MiVersion(4, 2, 0);

    private static final Pattern VERSION = Pattern.compile("(\\d{1,4})\\.(\\d{1,4})(?:\\.(\\d{1,4}))?(?:[.-].+)?");
    private static final Comparator<MiVersion> ORDER = Comparator.comparingInt(MiVersion::major)
            .thenComparingInt(MiVersion::minor).thenComparingInt(MiVersion::patch);

    /** Accepts {@code 4.2}, {@code 4.2.0} and suffixed forms such as {@code 4.2.0.133} or {@code 4.2.0-SNAPSHOT}. */
    @NotNull
    public static Optional<MiVersion> parse(String text) {
        assert text != null : "version text must not be null";
        Matcher matcher = VERSION.matcher(text.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new MiVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3))));
    }

    @Override
    public int compareTo(MiVersion other) {
        return ORDER.compare(this, other);
    }

    @NotNull
    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
