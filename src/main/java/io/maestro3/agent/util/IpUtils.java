/*
 * Copyright 2023 Maestro Cloud Control LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package io.maestro3.agent.util;

import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;


public final class IpUtils {

    private static final Comparator<IpPair> IP_PAIR_COMPARATOR = Comparator.comparingLong((IpPair p) -> p.decIp)
        .thenComparing(p -> p.isLeft);

    private IpUtils() {
        throw new UnsupportedOperationException("Instantiation is forbidden.");
    }

    public static int calculateIpCountInRanges(List<Pair<String, String>> pairs) {
        List<IpPair> ipPairs = new ArrayList<>();
        pairs.forEach(p -> {
            ipPairs.add(new IpPair(p.getLeft(), true));
            ipPairs.add(new IpPair(p.getRight(), false));
        });
        ipPairs.sort(IP_PAIR_COMPARATOR);
        return calculate(ipPairs);
    }

    private static int calculate(List<IpPair> ipPairCollection) {
        int sum = 0;
        int overlay = 0;
        for (int i = 0; i < ipPairCollection.size(); i++) {
            if (overlay != 0) {
                sum += ipPairCollection.get(i).decIp - ipPairCollection.get(i - 1).decIp;
            }
            if (ipPairCollection.get(i).isLeft) {
                overlay++;
            } else {
                if (overlay == 1) {
                    sum++;
                }
                overlay--;
            }
        }
        return sum;
    }

    private static class IpPair {
        private String ip;
        private long decIp;
        private boolean isLeft;

        public IpPair(String ip, boolean isLeft) {
            this.ip = ip;
            this.decIp = stringIpToDec(ip);
            this.isLeft = isLeft;
        }

        private long stringIpToDec(String stringIp) {
            long result = 0;
            String[] ipAddressInArray = stringIp.split("\\.");
            for (int i = 3; i >= 0; i--) {
                long ip = Long.parseLong(ipAddressInArray[3 - i]);
                result |= ip << (i * 8);
            }
            return result;
        }


        @Override
        public String toString() {
            return "IpPair{" +
                "ip='" + ip + '\'' +
                ", decIp=" + decIp +
                ", isLeft=" + isLeft +
                '}';
        }
    }
}
