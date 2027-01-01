/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.audio.source.youtube;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.mozilla.javascript.CompilerEnvirons;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.Node;
import org.mozilla.javascript.Parser;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.ast.Assignment;
import org.mozilla.javascript.ast.AstNode;
import org.mozilla.javascript.ast.AstRoot;
import org.mozilla.javascript.ast.ElementGet;
import org.mozilla.javascript.ast.ExpressionStatement;
import org.mozilla.javascript.ast.FunctionCall;
import org.mozilla.javascript.ast.FunctionNode;
import org.mozilla.javascript.ast.KeywordLiteral;
import org.mozilla.javascript.ast.Name;
import org.mozilla.javascript.ast.NumberLiteral;
import org.mozilla.javascript.ast.ParenthesizedExpression;
import org.mozilla.javascript.ast.PropertyGet;
import org.mozilla.javascript.ast.StringLiteral;
import org.mozilla.javascript.ast.VariableDeclaration;
import org.mozilla.javascript.ast.VariableInitializer;

public final class YoutubeCipher {
    private static final Pattern PLAYER_ID = Pattern.compile("\\\\?/s\\\\?/player\\\\?/([0-9a-f]{8})\\\\?/");
    private static final Pattern TIMESTAMP = Pattern.compile("(?:signatureTimestamp|sts)\\s*:\\s*(\\d{5})");
    private static final Pattern TV_TIMESTAMP = Pattern.compile("(?:signatureTimestamp|sts)\\s*:\\s*(\\d{5,9})");
    private static final long PLAYER_ID_TTL_MS = 3600000L;
    private static final int KEPT_PLAYERS = 2;
    private static final String SETUP = String.join((CharSequence)"\n", "var XMLHttpRequest = { prototype: {} };", "var location = { hash: '', host: 'www.youtube.com', hostname: 'www.youtube.com',", "  href: 'https://www.youtube.com/watch?v=cdisc', origin: 'https://www.youtube.com',", "  password: '', pathname: '/watch', port: '', protocol: 'https:', search: '?v=cdisc', username: '' };", "var document = Object.create(null);", "var navigator = Object.create(null);", "var self = this;", "var window = this;", "var _cdisc = {};");
    private final HttpClient http;
    private final Map<String, Solver> solvers = new LinkedHashMap<String, Solver>(4, 0.75f, true){

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Solver> eldest) {
            return this.size() > 2;
        }
    };
    private final Map<String, Integer> tvTimestamps = new LinkedHashMap<String, Integer>(4, 0.75f, true){

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return this.size() > 2;
        }
    };
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private String currentPlayer;
    private long currentPlayerUntil;

    public YoutubeCipher(HttpClient http) {
        this.http = http;
    }

    public static String playerIdIn(String text) {
        if (text == null) {
            return null;
        }
        Matcher found = PLAYER_ID.matcher(text);
        return found.find() ? found.group(1) : null;
    }

    public void warmUp() {
        this.refreshLater();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public String currentPlayerId() throws IOException {
        boolean stale;
        String known;
        YoutubeCipher youtubeCipher = this;
        synchronized (youtubeCipher) {
            known = this.currentPlayer;
            stale = System.currentTimeMillis() > this.currentPlayerUntil;
        }
        if (known == null) {
            return this.refreshPlayer();
        }
        if (stale) {
            this.refreshLater();
        }
        return known;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private String refreshPlayer() throws IOException {
        String id = YoutubeCipher.playerIdIn(this.get("https://www.youtube.com/iframe_api"));
        if (id == null) {
            throw new IOException("the iframe API named no player");
        }
        this.solver(id);
        YoutubeCipher youtubeCipher = this;
        synchronized (youtubeCipher) {
            this.currentPlayer = id;
            this.currentPlayerUntil = System.currentTimeMillis() + 3600000L;
        }
        return id;
    }

    private void refreshLater() {
        if (!this.refreshing.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                this.refreshPlayer();
            }
            catch (IOException iOException) {
            }
            finally {
                this.refreshing.set(false);
            }
        });
    }

    public int signatureTimestamp(String playerId) throws IOException {
        return this.solver((String)playerId).timestamp;
    }

    static String tvPlayerUrl(String playerId) {
        return "https://www.youtube.com/s/player/" + playerId + "/player_ias_tcl.vflset/en_US/base.js";
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public int tvSignatureTimestamp(String playerId) throws IOException {
        Map<String, Integer> map = this.tvTimestamps;
        synchronized (map) {
            Integer known = this.tvTimestamps.get(playerId);
            if (known != null) {
                return known;
            }
        }
        int stamp = 0;
        try {
            Matcher sts = TV_TIMESTAMP.matcher(this.get(YoutubeCipher.tvPlayerUrl(playerId)));
            if (sts.find()) {
                stamp = Integer.parseInt(sts.group(1));
            }
        }
        catch (IOException | NumberFormatException exception) {
            // empty catch block
        }
        if (stamp == 0) {
            return this.signatureTimestamp(playerId);
        }
        Map<String, Integer> map2 = this.tvTimestamps;
        synchronized (map2) {
            this.tvTimestamps.put(playerId, stamp);
        }
        return stamp;
    }

    public String resolve(String playerId, String url, String signature, String signatureKey) throws IOException {
        String n;
        if (signature == null && YoutubeCipher.queryParam(url, "n") == null) {
            return url;
        }
        Solver solver = this.solver(playerId);
        Object resolved = url;
        if (signature != null) {
            String key = signatureKey == null || signatureKey.isBlank() ? "sig" : signatureKey;
            resolved = (String)resolved + (((String)resolved).contains("?") ? "&" : "?") + key + "=" + URLEncoder.encode(solver.solve("sig", signature), StandardCharsets.UTF_8);
        }
        if ((n = YoutubeCipher.queryParam((String)resolved, "n")) != null) {
            String solved = URLEncoder.encode(solver.solve("n", URLDecoder.decode(n, StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
            resolved = ((String)resolved).replaceFirst("([?&])n=" + Pattern.quote(n) + "(?=&|$)", "$1n=" + Matcher.quoteReplacement(solved));
        }
        return resolved;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private Solver solver(String playerId) throws IOException {
        Solver made;
        Map<String, Solver> map = this.solvers;
        synchronized (map) {
            Solver known = this.solvers.get(playerId);
            if (known != null) {
                return known;
            }
        }
        String script = this.get("https://www.youtube.com/s/player/" + playerId + "/player_ias.vflset/en_US/base.js");
        try {
            made = Solver.load(script);
        }
        catch (RuntimeException e) {
            throw new IOException("couldn't read player " + playerId + ": " + e.getMessage(), e);
        }
        Map<String, Solver> map2 = this.solvers;
        synchronized (map2) {
            this.solvers.put(playerId, made);
        }
        return made;
    }

    private String get(String url) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20L)).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/152.0.0.0 Safari/537.36").GET().build();
        try {
            HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IOException(url + " answered " + response.statusCode());
            }
            return response.body();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while fetching " + url, e);
        }
    }

    private static String queryParam(String url, String key) {
        int start = url.indexOf(63);
        if (start < 0) {
            return null;
        }
        for (String pair : url.substring(start + 1).split("&")) {
            if (!pair.startsWith(key + "=")) continue;
            return pair.substring(key.length() + 1);
        }
        return null;
    }

    private static final class Solver {
        private final Scriptable scope;
        private final List<Function> candidates;
        private final int timestamp;

        private Solver(Scriptable scope, List<Function> candidates, int timestamp) {
            this.scope = scope;
            this.candidates = candidates;
            this.timestamp = timestamp;
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        static Solver load(String script) {
            Matcher sts = TIMESTAMP.matcher(script);
            int timestamp = sts.find() ? Integer.parseInt(sts.group(1)) : 0;
            CompilerEnvirons env = new CompilerEnvirons();
            env.setLanguageVersion(200);
            env.setRecordingComments(false);
            AstRoot root = new Parser(env).parse(script, "player.js", 1);
            AstNode body = Solver.wrapper(root).getBody();
            boolean windowFirst = root.getFirstChild() != root.getLastChild();
            StringBuilder source = new StringBuilder(script);
            ArrayList<String> names = new ArrayList<String>();
            ArrayList<AstNode> guarded = new ArrayList<AstNode>();
            for (Node child = body.getFirstChild(); child != null; child = child.getNext()) {
                String name;
                ExpressionStatement expression;
                AstNode statement = (AstNode)child;
                if (windowFirst) {
                    windowFirst = false;
                    Solver.blank(source, statement);
                    continue;
                }
                if (statement instanceof ExpressionStatement && !Solver.keeps((expression = (ExpressionStatement)statement).getExpression())) {
                    Solver.blank(source, statement);
                    continue;
                }
                if (Solver.guardable(statement)) {
                    guarded.add(statement);
                }
                if ((name = Solver.urlBuilder(statement, script)) == null) continue;
                names.add(name);
            }
            if (names.isEmpty()) {
                throw new IllegalStateException("no URL builder in the player");
            }
            StringBuilder injected = new StringBuilder(";_cdisc.solvers=[");
            for (int i = 0; i < names.size(); ++i) {
                if (i > 0) {
                    injected.append(',');
                }
                injected.append(Solver.solverFor((String)names.get(i)));
            }
            injected.append("];");
            int close = body.getAbsolutePosition() + body.getLength() - 1;
            if (source.charAt(close) != '}') {
                throw new IllegalStateException("the player body ends oddly");
            }
            source.insert(close, injected);
            for (int i = guarded.size() - 1; i >= 0; --i) {
                AstNode statement = (AstNode)guarded.get(i);
                int at = statement.getAbsolutePosition();
                source.insert(at + statement.getLength(), "}catch(_cdisc_e){}");
                source.insert(at, "try{");
            }
            Context cx = Solver.enter();
            try {
                ScriptableObject scope = cx.initStandardObjects();
                cx.evaluateString(scope, SETUP, "setup.js", 1, null);
                cx.evaluateString(scope, source.toString(), "player.js", 1, null);
                Scriptable result = (Scriptable)scope.get("_cdisc", (Scriptable)scope);
                ArrayList<Function> candidates = new ArrayList<Function>();
                for (Object solver : ((NativeArray)result.get("solvers", result)).toArray()) {
                    candidates.add((Function)solver);
                }
                Solver solver = new Solver(scope, candidates, timestamp);
                return solver;
            }
            finally {
                Context.exit();
            }
        }

        /*
         * WARNING - Removed try catching itself - possible behaviour change.
         */
        synchronized String solve(String kind, String value) {
            Context cx = Solver.enter();
            try {
                LinkedHashSet<String> answers = new LinkedHashSet<String>();
                ArrayList<String> errors = new ArrayList<String>();
                for (Function candidate : this.candidates) {
                    try {
                        Scriptable input = cx.newObject(this.scope);
                        input.put(kind, input, (Object)value);
                        Scriptable output = (Scriptable)candidate.call(cx, this.scope, this.scope, new Object[]{input});
                        Object answer = output.get(kind, output);
                        if (answer == null || answer == Scriptable.NOT_FOUND || answer instanceof Undefined) continue;
                        answers.add(Context.toString(answer));
                    }
                    catch (RuntimeException e) {
                        errors.add(e.getMessage());
                    }
                }
                if (answers.size() != 1) {
                    throw new IllegalStateException("the player solved " + kind + " " + answers.size() + " ways" + (String)(errors.isEmpty() ? "" : ": " + String.valueOf(errors)));
                }
                String string = (String)answers.iterator().next();
                return string;
            }
            finally {
                Context.exit();
            }
        }

        private static Context enter() {
            Context cx = Context.enter();
            cx.setLanguageVersion(200);
            cx.setOptimizationLevel(-1);
            return cx;
        }

        private static FunctionNode wrapper(AstRoot root) {
            ExpressionStatement statement;
            Node node = root.getLastChild();
            if (!(node instanceof ExpressionStatement) || !((node = (statement = (ExpressionStatement)node).getExpression()) instanceof FunctionCall)) {
                throw new IllegalStateException("the player is not one wrapped call");
            }
            FunctionCall call = (FunctionCall)node;
            AstNode target = call.getTarget();
            if (target instanceof PropertyGet) {
                PropertyGet member = (PropertyGet)target;
                target = member.getTarget();
            }
            while (target instanceof ParenthesizedExpression) {
                ParenthesizedExpression parens = (ParenthesizedExpression)target;
                target = parens.getExpression();
            }
            if (!(target instanceof FunctionNode)) {
                throw new IllegalStateException("the player is not wrapped in a function");
            }
            FunctionNode function = (FunctionNode)target;
            return function;
        }

        private static boolean guardable(AstNode statement) {
            if (statement instanceof FunctionNode) {
                return false;
            }
            if (statement instanceof VariableDeclaration) {
                VariableDeclaration declaration = (VariableDeclaration)statement;
                return declaration.isVar();
            }
            return statement instanceof ExpressionStatement;
        }

        private static boolean keeps(AstNode expression) {
            return expression instanceof Assignment || expression instanceof StringLiteral || expression instanceof NumberLiteral || expression instanceof KeywordLiteral;
        }

        private static String urlBuilder(AstNode statement, String script) {
            FunctionNode function;
            Assignment assignment;
            ExpressionStatement expression;
            AstNode astNode;
            if (statement instanceof ExpressionStatement && (astNode = (expression = (ExpressionStatement)statement).getExpression()) instanceof Assignment && "=".equals(AstNode.operatorToString((assignment = (Assignment)astNode).getOperator())) && (astNode = assignment.getRight()) instanceof FunctionNode) {
                FunctionNode function2 = (FunctionNode)astNode;
                if (assignment.getLeft() instanceof Name || assignment.getLeft() instanceof PropertyGet || assignment.getLeft() instanceof ElementGet) {
                    return Solver.marked(function2) ? Solver.text(script, assignment.getLeft()) : null;
                }
            }
            if (statement instanceof FunctionNode && (function = (FunctionNode)statement).getFunctionName() != null) {
                return Solver.marked(function) ? function.getFunctionName().getIdentifier() : null;
            }
            if (statement instanceof VariableDeclaration) {
                VariableDeclaration declaration = (VariableDeclaration)statement;
                for (VariableInitializer variable : declaration.getVariables()) {
                    AstNode astNode2 = variable.getInitializer();
                    if (!(astNode2 instanceof FunctionNode)) continue;
                    FunctionNode function3 = (FunctionNode)astNode2;
                    astNode2 = variable.getTarget();
                    if (!(astNode2 instanceof Name)) continue;
                    Name name = (Name)astNode2;
                    if (!Solver.marked(function3)) continue;
                    return name.getIdentifier();
                }
            }
            return null;
        }

        private static boolean marked(FunctionNode function) {
            for (Node child = function.getBody().getFirstChild(); child != null; child = child.getNext()) {
                StringLiteral second;
                StringLiteral first;
                AstNode astNode;
                AstNode astNode2;
                ExpressionStatement statement;
                AstNode astNode3;
                if (!(child instanceof ExpressionStatement) || !((astNode3 = (statement = (ExpressionStatement)child).getExpression()) instanceof FunctionCall)) continue;
                FunctionCall call = (FunctionCall)astNode3;
                AstNode target = call.getTarget();
                if (target instanceof PropertyGet) {
                    PropertyGet member = (PropertyGet)target;
                    astNode2 = member.getTarget();
                } else if (target instanceof ElementGet) {
                    ElementGet element = (ElementGet)target;
                    astNode2 = element.getTarget();
                } else {
                    astNode2 = null;
                }
                AstNode object = astNode2;
                List<AstNode> args = call.getArguments();
                if (!(object instanceof Name) || args.size() != 2 || !((astNode = args.get(0)) instanceof StringLiteral) || !"alr".equals((first = (StringLiteral)astNode).getValue()) || !((astNode = args.get(1)) instanceof StringLiteral) || !"yes".equals((second = (StringLiteral)astNode).getValue())) continue;
                return true;
            }
            return false;
        }

        private static String solverFor(String builder) {
            return "function(input){var url=(" + builder + ")('https://youtube.com/watch?v=cdisc','s',input.sig?encodeURIComponent(input.sig):undefined);url.set('n',input.n);var proto=Object.getPrototypeOf(url);var keys=Object.keys(proto).concat(Object.getOwnPropertyNames(proto));for(var i=0;i<keys.length;i++){if(['constructor','set','get','clone'].indexOf(keys[i])<0){url[keys[i]]();break;}}var s=url.get('s');var n=url.get('n');return {sig:s?decodeURIComponent(s):null,n:n==null?null:n};}";
        }

        private static String text(String script, AstNode node) {
            int at = node.getAbsolutePosition();
            return script.substring(at, at + node.getLength());
        }

        private static void blank(StringBuilder source, AstNode node) {
            int at = node.getAbsolutePosition();
            int end = at + node.getLength();
            source.setCharAt(at, ';');
            for (int i = at + 1; i < end; ++i) {
                if (source.charAt(i) == '\n') continue;
                source.setCharAt(i, ' ');
            }
        }
    }
}

