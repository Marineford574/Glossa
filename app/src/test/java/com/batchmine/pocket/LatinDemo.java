package com.batchmine.pocket;

/** A small Latin plan as the PC gives it. All its Latin is made up for the tests; nothing here is from a book. */
final class LatinDemo {
    private LatinDemo() { }

    static final String STEPS = "[\"words\",\"notes\",\"listen\",\"read\",\"again\",\"grammar\",\"exercises\",\"story\",\"tell\",\"test\"]";

    private static String word(int nid, String w, String en, String sent) {
        return "{\"nid\":" + nid + ",\"ch\":\"FR I\",\"w\":\"" + w + "\",\"forms\":\"" + w + ", …\",\"kind\":\"noun\",\"def\":[\"" + en + "\"],\"sent\":\"" + sent + "\",\"bold\":[],\"tr\":\"\",\"audio\":\"\"}";
    }

    private static String chapter(int n, String roman, String title, int left) {
        return "{\"n\":" + n + ",\"roman\":\"" + roman + "\",\"title\":\"" + title + "\",\"words\":10,\"studied\":10,\"about\":7,\"known\":5,\"due\":2,\"paused\":0,\"left\":" + left + ",\"grammar\":[\"Subject\"],\"steps\":" + STEPS + ",\"done\":[]}";
    }

    private static String ask(int id, String q, String right) { return "{\"src\":\"word\",\"id\":" + id + ",\"q\":\"" + q + "\",\"options\":[\"" + right + "\",\"moon\",\"cart\"],\"answer\":\"" + right + "\",\"why\":\"\"}"; }

    private static final String GRAM = "{\"src\":\"gram\",\"id\":\"la_subj\",\"gram\":\"la_subj\",\"q\":\"___ currit.\",\"options\":[\"Canis\",\"Canem\"],\"answer\":\"Canis\",\"why\":\"The subject is in the nominative.\"}";
    private static final String BOOK = "{\"src\":\"book\",\"id\":\"P1.1/1\",\"gram\":\"la_subj\",\"q\":\"Can_ currit.\",\"do\":\"Write the ending.\",\"options\":null,\"answer\":\"Canis currit.\",\"why\":\"\",\"bank\":null,\"ex\":{\"kind\":\"gaps\",\"item\":{\"n\":1,\"t\":\"Can_ currit.\",\"a\":[[\"is\"]]}}}";

    static String more() {
        return "{\"words\":[" + word(1, "canis", "dog", "Canis currit.") + "," + word(2, "fēlēs", "cat", "Fēlēs dormit.") + "],\"new\":[{\"nid\":9,\"w\":\"mūs\",\"gloss\":\"mouse\"}],\"all\":[{\"w\":\"canis\",\"gloss\":\"dog\"}],"
                + "\"notes\":[{\"s\":0,\"h\":\"A dog and a cat\",\"b\":[{\"k\":\"p\",\"t\":\"The dog is *canis*.\"},{\"k\":\"t\",\"r\":[[\"one\",\"canis\"],[\"many\",\"canēs\"]]}],\"pts\":[]},{\"s\":\"rome\",\"h\":\"\",\"b\":[{\"k\":\"p\",\"t\":\"Romans had dogs.\"}],\"pts\":[]}],"
                + "\"exercises\":[{\"id\":\"P1.1\",\"book\":\"More practice\",\"n\":1,\"lec\":\"\",\"kind\":\"gaps\",\"pts\":[\"la_subj\"],\"do\":\"Write the ending.\",\"bank\":null,\"pic\":null,\"items\":[{\"n\":1,\"t\":\"Can_ currit.\",\"a\":[[\"is\"]]},{\"n\":2,\"t\":\"Fēl_ dorm_.\",\"a\":[[\"ēs\"],[\"it\"]]}],\"did\":{}},"
                + "{\"id\":\"P1.2\",\"book\":\"More practice\",\"n\":2,\"lec\":\"\",\"kind\":\"match\",\"pts\":[],\"do\":\"Choose the answer.\",\"bank\":[\"Canis currit.\",\"Fēlēs dormit.\"],\"pic\":null,\"items\":[{\"n\":1,\"t\":\"Quis dormit?\",\"a\":[\"Fēlēs dormit.\"]}],\"did\":{}}],"
                + "\"stories\":[{\"id\":\"S1.1\",\"n\":1,\"title\":\"Canis et fēlēs\",\"book\":\"Parvae fābulae\",\"words\":80,\"gl\":[],\"sound\":true,\"read\":false,\"key\":\"00000000000d\",\"at\":[1,2]}],"
                + "\"rec\":0,\"test\":[[" + ask(1, "canis", "dog") + "," + GRAM + "," + BOOK + "]],\"ex\":[[" + ask(2, "fēlēs", "cat") + "," + GRAM + "," + BOOK + "]],\"tell\":null}";
    }

    static String pack() {
        long now = System.currentTimeMillis() / 1000;
        return "{\"at\":" + (now - 3600) + ",\"strict\":true,\"lang\":\"la\",\"t\":" + now + ",\"daystart\":0,\"steps\":[],\"studied\":20,\"known\":10,\"about\":14,\"chap\":1,\"last\":2,\"chapters\":[" + chapter(1, "I", "Canis", 2) + "," + chapter(2, "II", "Fēlēs", 2) + "],"
                + "\"check\":{\"skipped\":true},\"books\":[{\"id\":\"fr\",\"name\":\"Familia Romana\",\"from\":1,\"to\":35}],\"part\":\"Familia Romana\",\"next\":\"words\",\"pace\":{\"week\":1,\"left\":2,\"end\":\"2027-03-01\"},\"paces\":[0.5,1,2],\"day\":{},\"days\":{},"
                + "\"due\":[" + word(1, "canis", "dog", "Canis currit.") + "," + word(2, "fēlēs", "cat", "Fēlēs dormit.") + "],\"more\":{\"1\":" + more() + ",\"2\":" + more() + "},\"book\":{\"key\":\"00000000000c\",\"at\":{\"1\":[1,2]}},\"along\":false,"
                + "\"points\":{\"la_subj\":{\"name\":\"Subject\",\"explain\":\"The subject is in the nominative.\"}},\"telling\":[],\"ai\":\"claude\"}";
    }
}
