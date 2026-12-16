package com.smartclinic.knowledge;

import java.util.List;

/** Test access to package-private helpers. */
public final class KnowledgeAccess {
    private KnowledgeAccess() {}
    public static List<String> words(String s) { return KnowledgeService.words(s); }
    public static int score(KnowledgeArticle a, List<String> w) { return KnowledgeService.score(a, w); }
}
