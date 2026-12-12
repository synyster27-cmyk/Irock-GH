package android.graphics
class Bitmap(val width:Int,val height:Int) {
  private val data=IntArray(width*height)
  fun getPixels(dst:IntArray, offset:Int, stride:Int, x:Int,y:Int,w:Int,h:Int) { for(j in 0 until h) for(i in 0 until w) dst[offset+j*stride+i]=data[(y+j)*width+x+i] }
  fun setPixels(src:IntArray, offset:Int, stride:Int, x:Int,y:Int,w:Int,h:Int) { for(j in 0 until h) for(i in 0 until w) data[(y+j)*width+x+i]=src[offset+j*stride+i] }
}
