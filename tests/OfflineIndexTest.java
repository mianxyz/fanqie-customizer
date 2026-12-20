package io.github.mianxyz.fanqiecustomizer;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static io.github.mianxyz.fanqiecustomizer.OfflineIndex.*;
public final class OfflineIndexTest {
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        Path tmp=Files.createTempDirectory("pulp-offline-");
        try {
            Book book=new Book("12345","示例","甲",List.of(new Entry("101","第一章"),new Entry("102","第二章")));
            check(!validId("../1")&&!validId("00")&&!validId(" 1"));
            for(String account:new String[]{"..","/","",null}){
                try{new Inventory(tmp.toFile(),account,book);throw new AssertionError();}catch(IOException expected){}
            }
            Inventory index=new Inventory(tmp.toFile(),"0",book);
            check(index.scan(false).saved()==0);
            Path dir=Files.createDirectories(tmp.resolve("0/prefix_public_12345"));
            String data="{\"book_id\":\"12345\",\"chapter_id\":\"101\",\"content\":\"a sample chapter\"}";
            Path first=dir.resolve(""+("101".hashCode())),last=dir.resolve(""+("102".hashCode()));
            Files.writeString(first,data);
            Files.writeString(last,data);
            Result r=index.scan(false);
            check(r.saved()==1 && !r.full() && r.suspect()==1 && Arrays.equals(r.filter(true,"2"),new int[]{1}));
            Files.writeString(last,data.replace("101","102").replace("12345","54321"));
            check(index.scan(false).saved()==1);
            Files.writeString(last,data.replace("101","102").replace("a sample chapter","").replace("{","{                  "));
            check(index.scan(false).suspect()==1);
            Files.writeString(last,data.replace("101","102").substring(0,data.length()-1));
            check(index.scan(false).saved()==1);
            Files.writeString(last,data.replace("101","102"));
            check(index.scan(false).full() && index.scan(false).bytes()==2*data.length());
            check(new Inventory(tmp.toFile(),"55",book).scan(false).saved()==0);
            check(r.filter(true,"一").length==0 && r.filter(false,"一").length==1);
            BitSet bits=new BitSet();bits.set(1);bits.set(4);bits.set(6);
            Book multi=new Book("12345","示例","乙",Collections.nCopies(8,book.entries().get(0)));
            check(new Result(multi,bits,0,0,0).missingRanges().equals("1、3–4、6…"));
            try{new Inventory(tmp.toFile(),"0",multi);throw new AssertionError();}catch(IOException expected){}
            Files.writeString(first,data.replace("101","302"));
            check(!index.scan(false).full());
            Files.writeString(first,data);
            check(index.scan(false).full());
            Pace pace=new Pace();
            pace.sample(0,200);pace.sample(6,2200);check(pace.rate()==3);
            pace.sample(6,9700);check(pace.rate()==0);
            pace.sample(20,10700);check(pace.rate()==14);
            pace.sample(5,10900);check(pace.rate()==0);
            Files.delete(first);
            check(!index.scan(false).full());
            System.out.println("OfflineIndexTest passed (missing, collision, wrong book, incomplete, restored, deleted)");
        } finally {
            try(var paths=Files.walk(tmp)){ for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); }
        }
    }
}
