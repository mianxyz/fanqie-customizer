package io.github.mianxyz.fanqiecustomizer;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import static java.nio.charset.StandardCharsets.UTF_8;
import static io.github.mianxyz.fanqiecustomizer.OfflineIndex.*;

public class BookWriterTest {
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    static String text(byte[] b){return new String(b,UTF_8);}
    public static void main(String[] args)throws Exception{
        check(BookWriter.available("小说",Set.of("小说.txt","小说 (1).jpg")).equals("小说 (2)"));
        check(!BookWriter.fileName("../ a/b :<>").contains("/"));
        check(BookWriter.fileName("  .hidden  ").equals("hidden"));
        Book b=new Book("71","书名 & <标题>","甲 & 乙",List.of(new Entry("12","第1章 星光"),new Entry("16","第2章 风 & 雨")));
        for(boolean cover:new boolean[]{false,true})for(boolean toc:new boolean[]{false,true}){
            ByteArrayOutputStream plain=new ByteArrayOutputStream(),epub=new ByteArrayOutputStream();
            int[] total={0};
            BookWriter.write(b,c->c.title()+"\n\n一 < 二 & 三\r\n　　🌙\u0007",plain,epub,cover?new byte[]{1,2}:null,toc,i->total[0]++);
            String txt=text(plain.toByteArray());
            check(txt.startsWith("\ufeff")&&txt.contains("\r\n第1章\r\n星光\r\n")&&txt.contains("目录")==toc&&!txt.contains("\u0007")&&total[0]==2);
            Map<String,byte[]> data=new LinkedHashMap<>();
            try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(epub.toByteArray()))){
                for(ZipEntry e;(e=in.getNextEntry())!=null;){
                    if(data.isEmpty())check(e.getName().equals("mimetype")&&e.getMethod()==0);
                    ByteArrayOutputStream buf=new ByteArrayOutputStream();
                    byte[] bytes=new byte[1024];int n;
                    while((n=in.read(bytes))>0)buf.write(bytes,0,n);
                    data.put(e.getName(),buf.toByteArray());
                    if(e.getName().matches(".+\\.(xml|xhtml|opf)"))DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(buf.toByteArray()));
                }
            }
            check(data.containsKey("EPUB/cover.jpg")==cover);
            check(text(data.get("EPUB/c1.xhtml")).contains("一 &lt; 二 &amp; 三"));
            check(text(data.get("EPUB/nav.xhtml")).contains("c2.xhtml"));
            check(text(data.get("EPUB/book.opf")).contains("idref=\"nav\"")==toc);
        }
        try{BookWriter.write(b,c->"",null,new ByteArrayOutputStream(),null,false,i->{});throw new AssertionError();}catch(IOException expected){}
        try{BookWriter.illustrated(b,c->new BookWriter.Part("图\ufffc\ufffc",List.of("https://example/1.jpg")),u->new byte[]{1},null,new ByteArrayOutputStream(),null,false,i->{});throw new AssertionError();}catch(IOException expected){}
        try{BookWriter.write(b,c->"ok",new ByteArrayOutputStream(),null,null,true,i->{throw new InterruptedIOException();});throw new AssertionError();}catch(InterruptedIOException expected){}
        System.out.println("BookWriterTest passed (TXT, EPUB, metadata, escaping, covers, TOC, duplicate names, empty and interrupted)");
    }
}
