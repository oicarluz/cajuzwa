import tempfile
import unittest
from pathlib import Path
import zipfile
from trim_material_icons import run, select, read_entries, is_jpms_descriptor

P = "androidx/compose/material/icons/rounded/"
A, B, C, N = (P + n + "Kt.class" for n in ["Add", "Chain", "Unused", "Nested"])
INNER = N[:-6] + "$Builder.class"
D = "androidx/compose/material/icons/automirrored/outlined/ArrowBackKt.class"
SUPPORT = "androidx/compose/material/icons/Icons$Rounded.class"
APP = "com/example/Main.class"

class TrimIconsTest(unittest.TestCase):
    def test_closure_and_exact_bytes(self):
        import subprocess
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            src = root / "src"
            files = {
                "androidx/compose/material/icons/rounded/AddKt.java": "package androidx.compose.material.icons.rounded; public class AddKt { public static int draw(){return ChainKt.draw();}}",
                "androidx/compose/material/icons/rounded/ChainKt.java": "package androidx.compose.material.icons.rounded; public class ChainKt { public static int draw(){return 7;}}",
                "androidx/compose/material/icons/rounded/UnusedKt.java": "package androidx.compose.material.icons.rounded; public class UnusedKt {}",
                "androidx/compose/material/icons/rounded/NestedKt.java": "package androidx.compose.material.icons.rounded; public class NestedKt { public static class Builder {} }",
                "androidx/compose/material/icons/automirrored/outlined/ArrowBackKt.java": "package androidx.compose.material.icons.automirrored.outlined; public class ArrowBackKt {}",
                "com/example/Main.java": 'package com.example; public class Main { public static void main(String[] args) throws Exception { if(androidx.compose.material.icons.rounded.AddKt.draw()!=7) throw new Error(); Class.forName("androidx.compose.material.icons.rounded.NestedKt$Builder"); Class.forName("androidx.compose.material.icons.automirrored.outlined.ArrowBackKt"); }}',
            }
            for name, content in files.items():
                p=src/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content)
            classes = root / "classes"
            subprocess.run(["javac","-d",str(classes),*[str(p) for p in src.rglob("*.java")]],check=True)
            baseline = read_entries([classes])
            out = root/"out.jar"
            run([classes],out)
            with zipfile.ZipFile(out) as z:
                self.assertNotIn(C,z.namelist())
                for n in [A,B,N,INNER,D,APP]:
                    self.assertEqual(baseline[n],z.read(n))
            subprocess.run(["java","-cp",str(out),"com.example.Main"],check=True)
    def test_closure_on_constant_strings(self):
        entries={APP:b"L"+A[:-6].encode()+b"; androidx.compose.material.icons.rounded.NestedKt$Builder",
                 A:b"L"+B[:-6].encode()+b";", B:b"vector", C:b"unused", N:b"nested", INNER:b"builder"}
        keep,_=select(entries)
        self.assertEqual(set(entries)-{C},keep)
    def test_non_vector_classes_never_removed(self):
        entries={APP:b"unrelated",SUPPORT:b"core",C:b"unused","META-INF/LICENSE":b"Apache"}
        keep,_=select(entries)
        self.assertEqual({APP,SUPPORT,"META-INF/LICENSE"},keep)
    def test_distinct_jvm_modules_are_not_android_classes(self):
        import subprocess
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            jars = []
            for i in (1,2):
                src = root/f"module{i}"
                src.mkdir()
                (src/"module-info.java").write_text(f"module example.module{i} {{}}")
                subprocess.run(["javac","-d",str(src),str(src/"module-info.java")],check=True)
                descriptor=(src/"module-info.class").read_bytes()
                self.assertTrue(is_jpms_descriptor("META-INF/versions/9/module-info.class",descriptor))
                jar=root/f"{i}.jar"
                with zipfile.ZipFile(jar,"w") as z:
                    z.writestr("META-INF/versions/9/module-info.class",descriptor)
                    z.writestr(f"example/Keep{i}.class",bytes([i]))
                jars.append(jar)
            entries=read_entries(jars)
            self.assertEqual({"example/Keep1.class": b"\x01", "example/Keep2.class": b"\x02"},entries)
            with self.assertRaises(ValueError):
                is_jpms_descriptor("module-info.class",b"not a module")

    def test_conflicting_duplicates_fail_not_overwrite(self):
        with tempfile.TemporaryDirectory() as temp:
            p=Path(temp)
            for i in (1,2):
                with zipfile.ZipFile(p/f"{i}.jar","w") as z: z.writestr(APP,bytes([i]))
            with self.assertRaises(ValueError): read_entries([p/"1.jar",p/"2.jar"])

if __name__ == "__main__": unittest.main()
