package io.github.mianxyz.fanqiecustomizer;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static io.github.mianxyz.fanqiecustomizer.OfflineIndex.*;
public final class ShelfQueueTest {
    private static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        check(BookPictures.noteMarkers("一<img class='bdFootnote' src='note'>二<img src='actual'>").equals("一〔注〕二<img src='actual'>"));
        File dir=Files.createTempDirectory("shelf").toFile();
        try{
            ChapterStore store=new ChapterStore(dir);
            store.put("c123",new byte[]{1,2,3});
            check(Arrays.equals(new ChapterStore(dir).load("c123"),new byte[]{1,2,3}));
            Files.write(new File(dir,"c123").toPath(),new byte[11]);
            check(store.load("c123")==null);
            store.put("c123",new byte[]{4});check(store.load("c123")[0]==4);
            try{store.load("../key");throw new AssertionError();}catch(IllegalArgumentException expected){}
        }finally{ChapterStore.remove(dir);}
        Book b=new Book("1","测试","甲",List.of(new Entry("1","第一章"),new Entry("2","第二章")));
        ByteArrayOutputStream epub=new ByteArrayOutputStream();
        int[] loads={0};
        BookWriter.illustrated(b,e->new BookWriter.Part("前\ufffc后",List.of("pic")),url->{loads[0]++;return new byte[]{1,2};},
                null,epub,null,false,n->{});
        check(loads[0]==1);
        int ok=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(epub.toByteArray()))){
            for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                if(entry.getName().equals("EPUB/art/1.jpg"))ok++;
                else if(entry.getName().matches("EPUB/c[12].xhtml|EPUB/book.opf")){
                    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                    for(int c;(c=zip.read())>=0;)bytes.write(c);
                    String xml=bytes.toString("UTF-8");
                    check(xml.contains("art/1.jpg"));
                    if(xml.contains("前"))check(xml.indexOf("前")<xml.indexOf("art/1.jpg")&&xml.indexOf("后")>xml.indexOf("art/1.jpg"));
                    ok++;
                }
            }
        }
        check(ok==4);
        check(ShelfPanel.isShelfFilterLabel("筛选"));
        check(ShelfPanel.isShelfFilterLabel(" 筛选 "));
        check(ShelfPanel.isShelfFilterLabel("筛选(2)"));
        check(!ShelfPanel.isShelfFilterLabel("编辑"));
        check(!ShelfPanel.isShelfFilterLabel(""));
        check(!ShelfPanel.isShelfFilterLabel(null));
        check(ShelfPanel.isBookshelfContainerClass("com.dragon.read.component.biz.impl.bookshelf.tab.NoInterceptCoordinatorLayout"));
        check(ShelfPanel.isBookshelfContainerClass("com.dragon.read.component.biz.impl.bookshelf.filter.filterpanel.BSFilterPanelLayout"));
        check(!ShelfPanel.isBookshelfContainerClass("com.dragon.read.component.biz.impl.NewBookMallFragment"));
        check(!ShelfPanel.isBookshelfContainerClass(null));
        check(ShelfPanel.isBookListClass("androidx.recyclerview.widget.RecyclerView"));
        check(ShelfPanel.isBookListClass("com.dragon.read.component.biz.impl.bookshelf.booklayout.RecyclerBookLayoutV2"));
        check(!ShelfPanel.isBookListClass("android.widget.LinearLayout"));
        String sp = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/ShelfPanel.kt"));
        check(!sp.contains("root.findViewById<View>(filter)"));
        check(sp.contains("findBookshelfFilterFallback(root)") && sp.contains("findHorizontalFilterLayout(sibling, 0)"));
        System.out.println("ShelfQueueTest passed (resume, corruption, path, inline art, deduplication, manifest, shelf filter lookup)");
    }
}
