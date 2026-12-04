import {test} from 'node:test';
import assert from 'node:assert/strict';
import {productImageBlob} from '../src/features/products/image-upload.ts';
test('prepared product photo becomes a binary multipart payload without fetching a data URL',async()=>{
 const bytes=Uint8Array.of(137,80,78,71,13,10,26,10);const value='data:image/png;base64,'+Buffer.from(bytes).toString('base64');
 const blob=productImageBlob(value);assert.equal(blob.type,'image/png');assert.deepEqual(new Uint8Array(await blob.arrayBuffer()),bytes);
});
test('product upload rejects external sources, active formats and oversized prepared images',()=>{
 for(const value of ['https://example.com/photo.png','data:image/svg+xml;base64,PHN2Zz4=','data:image/png;base64,','data:text/html;base64,SGk='])assert.throws(()=>productImageBlob(value));
 assert.throws(()=>productImageBlob('data:image/jpeg;base64,'+Buffer.alloc(5*1024*1024+1).toString('base64')));
});
