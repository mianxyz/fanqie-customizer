package io.github.mianxyz.fanqiecustomizer;

import dalvik.system.PathClassLoader;
import java.lang.reflect.Modifier;
import java.util.concurrent.TimeUnit;

/** Android-only, read-only check. No host class initialization, network or user data. */
public final class ReaderApiCheck {
    private static ClassLoader loader;
    private static int verified;
    private static Class<?> type(String name) throws Exception {
        return Class.forName(name, false, loader);
    }
    private static void field(Class<?> owner, String name, Class<?> expected, boolean shared) throws Exception {
        var f = owner.getField(name);
        if (Modifier.isStatic(f.getModifiers()) != shared || !expected.isAssignableFrom(f.getType()))
            throw new AssertionError(f);
        verified++;
    }
    private static void method(Class<?> owner, String name, Class<?> result, Class<?>... args) throws Exception {
        var m = owner.getMethod(name, args);
        if (!result.isAssignableFrom(m.getReturnType())) throw new AssertionError(m);
        verified++;
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected package, versionCode, APK path");
        String pkg = args[0];
        long code = Long.parseLong(args[1]);
        if (!Rules.supportedPackage(pkg, code)) throw new IllegalArgumentException("Unknown package/version");
        loader = new PathClassLoader(args[2], ClassLoader.getSystemClassLoader().getParent());
        HostSymbolData.registerCurrent(pkg, code);
        HostSymbols.initialize(pkg, code, loader, null);
        BookProfile profile = HostSymbols.books();
        Class<?> row = type(profile.shelfItem()), request = type(profile.requestType());
        Class<?> reader = type("com.dragon.reader.lib.ReaderClient");
        Class<?> api = type("com.dragon.read.reader.services.t");
        Class<?> catalog = type("com.dragon.read.reader.services.s");
        Class<?> single = type("io.reactivex.Single");
        Class<?> cache = type("com.dragon.read.reader.depend.data.CatalogCache");
        type(profile.downloadView());
        type("com.dragon.read.component.download.impl.DownloadManagementActivity");
        method(row, "getBookId", String.class);
        method(row, "getBookType", type("com.dragon.read.pages.bookshelf.model.BookType"));
        field(row, "M", boolean.class, false);
        for (String key : new String[]{"e", "a", "g"}) field(row, key, String.class, false);
        request.getConstructor();
        for (String key : new String[]{"a", "b"}) field(request, key, String.class, false);
        field(api, "a", api, true);
        field(catalog, "a", catalog, true);
        method(api, profile.requestMethod(), single, request);
        method(api, profile.readerMethod(), single, reader, String.class, String.class);
        method(catalog, "h", cache, String.class);
        method(catalog, "l", single, String.class);
        method(cache, "getChapterItemList", java.util.Map.class);
        method(single, "timeout", single, long.class, TimeUnit.class);
        method(single, "blockingGet", Object.class);
        Class<?> account = type("com.dragon.read.component.download.base.ns.IDownloadModuleService");
        Class<?> shelf = type("com.dragon.read.component.biz.api.NsBookshelfApi");
        field(account, "IMPL", account, true);
        field(shelf, "IMPL", shelf, true);
        method(account, "getUserId", String.class);
        method(shelf, "getBookshelfDataList", java.util.List.class);
        Class<?> activity = type("com.dragon.read.reader.ui.ReaderActivity");
        method(activity, "getBookId", String.class);
        method(activity, "getReaderClient", reader);
        method(activity, "onActivityResult", void.class, int.class, int.class, android.content.Intent.class);
        Class<?> provider = type("com.dragon.reader.lib.datalevel.AbsBookProviderProxy");
        Class<?> book = type("com.dragon.reader.lib.datalevel.model.Book");
        method(reader, "getBookProviderProxy", provider);
        method(reader, "isDestroy", boolean.class);
        field(provider, "b", book, false);
        method(book, "getChapterLinkedHashMap", java.util.Map.class);
        for (String key : new String[]{"getBookId", "getBookName", "getAuthorName", "getBookCoverUrl"})
            method(book, key, String.class);
        Class<?> item = type("com.dragon.reader.lib.datalevel.model.ChapterItem");
        method(item, "getChapterId", String.class);
        method(item, "getChapterName", String.class);
        Class<?> info = type("com.dragon.read.reader.download.ChapterInfo");
        for (String key : new String[]{"bookId", "chapterId", "content"}) field(info, key, String.class, false);
        ComposeState.factory(loader);
        if (verified != 37) throw new AssertionError("Expected 37 reader members, got " + verified);
        System.out.println(pkg + " " + code + " reader members verified=" + verified);
    }
}
