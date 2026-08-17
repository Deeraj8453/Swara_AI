import ast
import operator as op
from src.ai.tools.base import BaseTool

class CalculatorTool(BaseTool):
    @property
    def name(self) -> str:
        return "calculator"
        
    @property
    def schema(self) -> dict:
        return {
            "name": "calculator",
            "description": "Evaluates a mathematical expression and returns the result. Use this for math questions.",
            "parameters": {
                "type": "object",
                "properties": {
                    "expression": {
                        "type": "string",
                        "description": "A valid mathematical expression (e.g. '5 + 5 * 2')"
                    }
                },
                "required": ["expression"]
            }
        }
        
    async def execute(self, expression: str, **kwargs) -> str:
        # Supported operators
        operators = {
            ast.Add: op.add,
            ast.Sub: op.sub,
            ast.Mult: op.mul,
            ast.Div: op.truediv,
            ast.Pow: op.pow,
            ast.BitXor: op.xor,
            ast.USub: op.neg
        }
        
        def eval_expr(node):
            if isinstance(node, ast.Constant): # python >= 3.8
                return node.value
            elif isinstance(node, ast.BinOp): # <left> <operator> <right>
                return operators[type(node.op)](eval_expr(node.left), eval_expr(node.right))
            elif isinstance(node, ast.UnaryOp): # <operator> <operand> e.g., -1
                return operators[type(node.op)](eval_expr(node.operand))
            else:
                raise TypeError(node)
                
        try:
            tree = ast.parse(expression, mode='eval').body
            result = eval_expr(tree)
            return f"The result of {expression} is {result} [Source: CalculatorTool]"
        except Exception as e:
            return f"Error computing expression '{expression}': {e}"
