import unittest
from evaluate_metadata import matches, parameter_names

class MetadataMatchingTest(unittest.TestCase):
    def test_explicit_overload_and_return(self):
        fact = dict(kind='bridge', implementation='p.B', members=[dict(signature='Lp/B;->call(Ljava/lang/String;I)V')])
        self.assertFalse(matches('other.p.B.call(String,int)', 'bridges', fact))
        self.assertFalse(matches('p.B.call(lang.String,int)', 'bridges', fact))
        self.assertTrue(matches('B.call(String,int)', 'bridges', fact))
        self.assertTrue(matches('Lp/B;->call(Ljava/lang/String;I)', 'bridges', fact))
        self.assertFalse(matches('B.call()', 'bridges', fact))
        self.assertFalse(matches('Lp/B;->call(Ljava/lang/String;I)Z', 'bridges', fact))
        self.assertFalse(matches('B.call(String,int)', 'callbacks', fact))

    def test_types_and_class_boundary(self):
        self.assertEqual(parameter_names('[I[[Ljava/lang/String;Z'), ['int[]', 'java.lang.String[][]', 'boolean'])
        self.assertIsNone(parameter_names('bad'))
        self.assertFalse(matches('B', 'bridges', dict(kind='bridge', implementation='p.NotB')))
        self.assertTrue(matches('B', 'bridges', dict(kind='bridge', implementation='p.B')))

    def test_setting_values(self):
        fact = dict(kind='setting', name='setJavaScriptEnabled', api='Landroid/webkit/WebSettings;->setJavaScriptEnabled(Z)V', values=['true'])
        self.assertTrue(matches(fact['api'] + ' = [true]', 'settings', fact))
        self.assertFalse(matches(fact['api'] + ' = [false]', 'settings', fact))
        self.assertFalse(matches('Other.setJavaScriptEnabled(...)', 'settings', fact))
        self.assertTrue(matches('WebSettings.setJavaScriptEnabled(...)', 'settings', fact))

if __name__ == '__main__':
    unittest.main()
